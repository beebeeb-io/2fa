import Foundation
import Observation

/// Reads the codes somebody keeps in Beebeeb Pass. What is asked and what is kept is core's: `OtpPassRun` makes the requests and reads the
/// answers, this only sends them. It has nothing to do with sync and also runs while that is off.
/// It runs when the app comes to the front, after unlocking and signing in, every 5 minutes while the app is in front, and when somebody asks
/// for it. Leaving the front ends it. Without internet it stops without a word: the codes that were read before stay.
@MainActor @Observable
final class PassRunner {
    private(set) var isRunning = false
    /// How the last run ended that got an answer. Only in memory.
    private(set) var lastOutcome: OtpPassOutcome?

    @ObservationIgnored private unowned let app: AppModel
    @ObservationIgnored private var inFront = false
    /// The run that is busy now. Only one at a time.
    @ObservationIgnored private var current: Task<Void, Never>?
    /// The account that run reads.
    @ObservationIgnored private var busyFor: String?
    /// The codes are being taken out of the file; a run waits for that.
    @ObservationIgnored private var forgetting: Task<Bool, Never>?
    @ObservationIgnored private var lastGood: Date?
    @ObservationIgnored private var everyFiveMinutes: Task<Void, Never>?

    init(app: AppModel) { self.app = app }

    /// Pass was read for who is signed in, now or at an earlier start.
    var hasRead: Bool {
        guard let person = app.account.person else { return false }
        return app.snapshot.passUserId == person.userId || lastOutcome == .upToDate
    }

    /// The first read after signing in or after turning the switch on.
    var isFirstRead: Bool { isRunning && app.settings.fromPass && app.account.person != nil && !hasRead }

    func setInFront(_ on: Bool) {
        guard on != inFront else { return }
        inFront = on
        everyFiveMinutes?.cancel()
        everyFiveMinutes = nil
        guard on else { current?.cancel(); return }
        now()
        everyFiveMinutes = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(300))
                guard !Task.isCancelled else { return }
                self?.now()
            }
        }
    }

    func now() { Task { await run() } }

    /// Comes back when the run is over. `asked`: a person wants it now, also when the last one was only just done.
    func run(asked: Bool = false) async {
        while true {
            if let forgetting { _ = await forgetting.value; continue }
            guard let busy = current else { break }
            await busy.value
            // One that was ended has read nothing for who asks now.
            if !busy.isCancelled { return }
        }
        guard inFront, app.stage == .ready, app.settings.fromPass, app.account.person != nil else { return }
        if !asked, let lastGood, (0..<60).contains(Date().timeIntervalSince(lastGood)) { return }
        // Time from the system, or the app could be put to sleep while core writes the file.
        let time = VaultTime()
        let task = Task {
            await once()
            current = nil
            busyFor = nil
            isRunning = false
            time.end()
        }
        current = task
        isRunning = true
        await task.value
    }

    /// Takes the codes from Pass out of the file, after ending the run that is busy. They are still in Pass. False when the file could not be
    /// written.
    func forget() async -> Bool {
        if let forgetting { return await forgetting.value }
        let busy = current
        busy?.cancel()
        let task = Task<Bool, Never> {
            await busy?.value
            var worked = true
            do { try await app.box.run { try $0.forgetPass() } } catch { worked = false }
            lastOutcome = nil
            lastGood = nil
            await app.reload()
            forgetting = nil
            return worked
        }
        forgetting = task
        return await task.value
    }

    /// A run is busy for somebody else than who is signed in now.
    var isBusyForAnother: Bool { busyFor != nil && busyFor != app.account.person?.userId }

    private func once() async {
        // Behind the lock nobody gets the key.
        guard let session = await app.account.session(), !Task.isCancelled else { return }
        busyFor = session.userId
        do {
            let run = try await app.box.runSlow { try $0.passRun(userId: session.userId, masterKey: session.masterKey) }
            var answer: AuthHttpResponse?
            steps: while true {
                try Task.checkCancellation()
                let last = answer
                switch try await VaultBox.away({ run.next(response: last) }) {
                case .send(let request):
                    answer = try await app.account.send(request, for: session.userId)
                case .done(let outcome):
                    if outcome == .signedOut { app.account.refused(last) }
                    if outcome == .upToDate { lastGood = Date() }
                    lastOutcome = outcome
                    break steps
                }
            }
        } catch {
            // No internet, the run was ended, somebody else signed in, or the file is busy. What was read before stays, and the next run
            // tries again. The page Sync says so while nothing was ever read.
        }
        await app.reload()
    }
}

extension AppModel {
    /// The codes from Pass, to see and copy. Only of who is signed in, and only while the switch is on. Until it is known who that is, what is
    /// in the file.
    var fromPass: [OtpItem] {
        guard settings.fromPass else { return [] }
        if account.isKnown {
            guard let person = account.person, snapshot.passUserId == person.userId else { return [] }
        }
        return sorted(snapshot.fromPass)
    }

    /// For a pull on the list: sync and Pass side by side, until both are done.
    func refresh() async {
        let pass = Task { await passRunner.run(asked: true) }
        await runner.run()
        await pass.value
    }

    /// The switch "Codes from Pass".
    func readPass(_ on: Bool) {
        guard on != settings.fromPass else { return }
        settings.fromPass = on
        Task {
            if on { await passRunner.run(asked: true) } else { await forgetPass() }
        }
    }

    /// Out of the file at once. When that fails nothing of it is shown any more, and the next time in front tries again.
    func forgetPass() async {
        if await !passRunner.forget(), !settings.fromPass { sayFailed(Words.tryAgain) }
    }

    /// Codes from Pass go when nobody is signed in, somebody else is, or the switch is off.
    func tidyPass() async {
        guard stage == .ready else { return }
        let inFile = snapshot.passUserId != nil || !snapshot.fromPass.isEmpty
        if !settings.fromPass {
            if inFile { await forgetPass() }
        } else if account.isKnown, passRunner.isBusyForAnother || inFile && snapshot.passUserId != account.person?.userId {
            await forgetPass()
        }
    }

    /// After every change of who is signed in: what belongs to somebody else goes first, then Pass is read.
    func passFollows() {
        Task {
            await tidyPass()
            await passRunner.run()
        }
    }
}
