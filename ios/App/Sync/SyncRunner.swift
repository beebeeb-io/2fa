import Foundation
import Network
import Observation
import UIKit

/// When sync runs. What it does is core's: `OtpSyncRun` makes the requests and reads the answers, this only sends them.
/// It runs when the app comes to the front, 2 seconds after a change, when the network returns, when the server says that
/// something changed, on a pull, every 60 seconds while the app is in front, and once more when the app leaves the front with
/// something to send. Without internet it stops without a word; the next run goes on.
@MainActor @Observable
final class SyncRunner {
    /// How a run ended.
    enum Ending {
        case done(OtpSyncOutcome)
        /// No answer of the server.
        case notReached
        /// Nothing to do, or for later: sync is off, nobody is signed in, or something else is busy with the account.
        case nothing
    }

    private(set) var isRunning = false
    /// The account is being emptied; no run starts by itself until that is over.
    private(set) var isHeld = false

    @ObservationIgnored private unowned let app: AppModel
    @ObservationIgnored private var inFront = false
    /// The run that is busy now. Only one at a time.
    @ObservationIgnored private var current: Task<Ending, Never>?
    /// Somebody asked for a run while one was busy: that one may have missed the last change.
    @ObservationIgnored private var again = false
    @ObservationIgnored private var online = true
    @ObservationIgnored private var soon: Task<Void, Never>?
    @ObservationIgnored private var everyMinute: Task<Void, Never>?
    @ObservationIgnored private var listening: Task<Void, Never>?
    @ObservationIgnored private let network = NWPathMonitor()

    init(app: AppModel) {
        self.app = app
        network.pathUpdateHandler = { [weak self] path in
            let online = path.status == .satisfied
            Task { @MainActor in self?.network(isOn: online) }
        }
        network.start(queue: DispatchQueue(label: "io.beebeeb.twofa.network"))
    }

    func setInFront(_ on: Bool) {
        guard on != inFront else { return }
        inFront = on
        everyMinute?.cancel()
        everyMinute = nil
        listen()
        if on {
            now()
            everyMinute = Task { [weak self] in
                while !Task.isCancelled {
                    try? await Task.sleep(for: .seconds(60))
                    guard !Task.isCancelled else { return }
                    self?.now()
                }
            }
        } else if soon != nil || app.syncState.waiting > 0 {
            // What still waits goes out before the phone puts the app to sleep.
            soon?.cancel()
            soon = nil
            // The time is asked for right here: a task may only get its turn when the app sleeps already.
            let time = BackgroundTime()
            time.start {}
            Task {
                await run()
                time.end()
            }
        }
    }

    /// The app is on its way out. App lock "Immediately" takes the key away as soon as it is gone, so what waits starts now.
    func leaving() {
        guard inFront, soon != nil || app.syncState.waiting > 0 else { return }
        soon?.cancel()
        soon = nil
        now()
    }

    /// Something changed on this phone.
    func changed() {
        soon?.cancel()
        soon = Task { [weak self] in
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            self?.soon = nil
            await self?.run()
        }
    }

    func now() { Task { await run() } }

    /// Hears from the server when another phone changed something. Only in front, and only for somebody who syncs: nobody else gets a
    /// connection to our server.
    private func listen() {
        guard inFront, app.syncState.on, app.account.person != nil else {
            listening?.cancel()
            listening = nil
            return
        }
        guard listening == nil else { return }
        listening = Task { [weak self] in
            guard let account = self?.app.account else { return }
            await account.whenCodesChange { self?.now() }
        }
    }

    /// For a pull on the list and for "Sync now": comes back when the run is over.
    @discardableResult
    func run() async -> Ending {
        if let busy = current {
            again = true
            let ending = await busy.value
            // The first one who waited starts the next run, the others wait for that one.
            if again { again = false; return await run() }
            return await current?.value ?? ending
        }
        // Sync can have gone on or off, and somebody can have signed in or out.
        listen()
        guard !isHeld, app.stage == .ready, app.syncState.on else { return .nothing }
        // The system gives a few seconds when the app leaves the front. When they are over the run is dropped: nothing is lost.
        let time = BackgroundTime()
        let task = Task {
            let ending = await once()
            current = nil
            isRunning = false
            time.end()
            return ending
        }
        current = task
        isRunning = true
        time.start { task.cancel() }
        return await task.value
    }

    /// For emptying the account: waits for the run that is busy and keeps others away, so that none reads the account halfway.
    /// The run after it finds out what became of an answer that got lost.
    func alone<T>(_ work: @MainActor () async -> T) async -> T {
        while let busy = current { _ = await busy.value }
        let time = BackgroundTime()
        time.start {}
        isHeld = true
        defer {
            isHeld = false
            time.end()
            now()
        }
        return await work()
    }

    /// Before signing out, while the session still works: sends what waits, for 4 seconds at most. True when it got through: only then is
    /// what this phone knows of the account true at this moment.
    func lastTry() async -> Bool {
        soon?.cancel()
        soon = nil
        let attempt = Attempt()
        Task { attempt.ending = await run() }
        for _ in 0..<40 where attempt.ending == nil { try? await Task.sleep(for: .milliseconds(100)) }
        let ending = attempt.ending
        current?.cancel()
        switch ending {
        case .done(.upToDate)?, .done(.limitReached)?: return true
        default: return false
        }
    }

    /// How the last try ended. Empty while it is busy.
    @MainActor
    private final class Attempt { var ending: Ending? }

    /// Somebody signed in and was not asked yet whether the codes may sync with that account.
    @ObservationIgnored var asksToSync = false

    /// One run, for `run` and for the work in `alone` only.
    func once() async -> Ending {
        guard let session = await app.account.session(), session.userId == app.syncState.userId else { return .nothing }
        var ending = Ending.nothing
        do {
            let run = try await app.box.runSlow { try $0.syncRun(userId: session.userId, masterKey: session.masterKey) }
            var answer: AuthHttpResponse?
            steps: while true {
                try Task.checkCancellation()
                let last = answer
                switch try await VaultBox.away({ run.next(response: last) }) {
                case .send(let request):
                    answer = try await app.account.send(request, for: session.userId)
                case .wait(let seconds):
                    // A long wait is for the next run.
                    guard seconds <= 30 else { break steps }
                    answer = nil
                    try await Task.sleep(for: .seconds(Int(seconds)))
                case .done(let report):
                    if report.outcome == .signedOut { app.account.refused(last) }
                    ending = .done(report.outcome)
                    break steps
                }
            }
        } catch is OtpError {
            // Sync went off, or another process is busy with a run.
        } catch is AccountGate.OtherAccount {
            // Somebody else signed in, or nobody is. What waits stays here.
        } catch {
            // No internet. Nothing is lost and nobody needs to know, except somebody who asked for it.
            ending = .notReached
        }
        await app.reload()
        // Sync can be off now without a question: this phone emptied the account and only heard of it in this run.
        if case .done(.upToDate) = ending, app.syncState.on, !app.snapshot.items.isEmpty { app.box.dropOld() }
        return ending
    }

    private func network(isOn: Bool) {
        let returned = isOn && !online
        online = isOn
        if returned, inFront { now() }
    }

    /// Time from the system to finish when the app leaves the front, asked for before the vault is touched.
    @MainActor
    private final class BackgroundTime {
        private var id = UIBackgroundTaskIdentifier.invalid

        func start(over: @escaping @MainActor () -> Void) {
            id = UIApplication.shared.beginBackgroundTask { [weak self] in
                over()
                self?.end()
            }
        }

        func end() {
            guard id != .invalid else { return }
            UIApplication.shared.endBackgroundTask(id)
            id = .invalid
        }
    }
}
