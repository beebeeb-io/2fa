import Observation
import SwiftUI
import WidgetKit

/// The state of the app. Screens read it and call it; the rules about codes are in core.
@MainActor @Observable
final class AppModel {
    enum Stage: Equatable {
        case opening
        case ready
        /// There may be codes, but they can't be shown. Never an empty list.
        case cantOpen(CantOpenReason)
    }

    let settings = PhoneSettings()
    let clock = CodeClock()
    let account = AccountGate()
    @ObservationIgnored let box = VaultBox.shared
    @ObservationIgnored private(set) lazy var runner = SyncRunner(app: self)
    @ObservationIgnored private(set) lazy var passRunner = PassRunner(app: self)

    private(set) var stage = Stage.opening
    private(set) var snapshot = OtpSnapshot(version: 0, items: [], groups: [], trash: [], fromPass: [], passUserId: nil)
    private(set) var backup = OtpBackupState(lastSavedMs: nil, changedSince: 0, codes: 0)
    private(set) var syncState = OtpSyncState(on: false, userId: nil, lastSyncedMs: nil, waiting: 0, outcome: nil)
    private(set) var risk = OtpAccountRisk.none

    // Where the person is. `AppModel+Navigation` changes the last three.
    var tab = MainTab.codes
    var codesPath: [CodesRoute] = []
    var searchPath: [CodesRoute] = []
    var settingsPath: [SettingsRoute] = []
    /// The chip above the list; nil is All.
    var group: String?
    var sheet: AppSheet?
    var cover: AppCover?
    var choosesPicture = false
    /// A new code from outside while the sign-in or an account page is open. Those stay open under it.
    var overAccount: AppSheet?
    @ObservationIgnored var afterClosing: (() -> Void)?
    /// A sheet, a full screen or the picture picker is there, also while it slides away. `closed()` ends it.
    @ObservationIgnored var isCovered = false

    /// A link started the app: its code comes before the welcome, this once.
    var skipsWelcome = false
    /// Somebody may be creating an account in the first screens. Nothing from outside takes those away.
    @ObservationIgnored var welcomeWasShown = false

    /// The row that is tinted for a moment because it is new.
    private(set) var justAdded: String?
    private(set) var message: Message?

    // What is on screen for a moment and never stored. `AppModel+Codes` fills it.
    var shownUntil: [String: Int64] = [:]
    var counters: [String: MadeCode] = [:]
    var copiedId: String?
    @ObservationIgnored var copiedTimer: Task<Void, Never>?
    /// Counter codes that are being made: a second tap must not use up another number.
    @ObservationIgnored var makingCounters: Set<String> = []

    /// "Not now" about codes that don't open. The banner comes back at the next start, the page Sync keeps saying it.
    var newMasterKeyLater = false
    /// The sign-in that is open was asked for to get the codes: sync then goes on by itself.
    @ObservationIgnored var signInIsForCodes = false

    @ObservationIgnored var waitingLink: URL?
    /// When a link came that is still on its way to the screen. The questions about sync wait for it, a few seconds at most.
    @ObservationIgnored var linkCameAt: Date?
    /// False as well while the app is only on its way to the front: a question of the system would be cancelled then.
    @ObservationIgnored var isInFront = false
    @ObservationIgnored var unlockedAt: Date?
    @ObservationIgnored private var messageTimer: Task<Void, Never>?
    @ObservationIgnored private var writtenVersion: UInt64?

    init() {
        account.connect(signedIn: { [weak self] in await self?.signedIn($0) },
                        signingOut: { [weak self] in await self?.signingOut() ?? true })
        Task { await start() }
    }

    // MARK: the vault

    /// Opens the vault. Also the "Try again" of a start that failed.
    func start() async {
        do {
            let email = account.person?.email
            let state = try await box.run { vault in
                _ = try? vault.cleanTrash()
                return VaultState(vault, email: email)
            }
            stage = .ready
            apply(state)
            runner.now()
            passRunner.now()
            followLink()
        } catch {
            stage = .cantOpen(CantOpenReason(error))
        }
    }

    /// Reads what another process or a sync changed.
    func reload() async {
        guard stage == .ready else { return }
        let email = account.person?.email
        if let state = try? await box.run({ vault in
            _ = try vault.refresh()
            return VaultState(vault, email: email)
        }) { apply(state) }
    }

    /// Every change goes through here: it runs off the main actor, the screen gets the new state, and sync follows.
    /// `slowly` for work with a password in it.
    @discardableResult
    func change<T: Sendable>(slowly: Bool = false, _ work: @escaping @Sendable (OtpVault) throws -> T) async throws -> T {
        let email = account.person?.email
        let both: @Sendable (OtpVault) throws -> (T, VaultState) = { vault in
            let value = try work(vault)
            return (value, VaultState(vault, email: email))
        }
        let (value, state) = try await (slowly ? box.runSlow(both) : box.run(both))
        apply(state)
        runner.changed()
        return value
    }

    /// A change where a failure is only a message at the bottom. True when it worked.
    @discardableResult
    func tryChange(_ work: @escaping @Sendable (OtpVault) throws -> Void) async -> Bool {
        do {
            try await change(work)
            return true
        } catch {
            // Of several codes the first ones can be changed already.
            await reload()
            sayFailed(Words.text(for: error))
            return false
        }
    }

    private func apply(_ state: VaultState) {
        // A slow answer never puts an older list back.
        if state.snapshot.version >= snapshot.version || state.snapshot.items.isEmpty { snapshot = state.snapshot }
        backup = state.backup
        syncState = state.sync
        risk = state.risk
        if let group, !snapshot.groups.contains(where: { $0.id == group }) { self.group = nil }
        if writtenVersion != snapshot.version {
            writtenVersion = snapshot.version
            clock.reload()
            settings.keepOnly(Set((snapshot.items + snapshot.fromPass).map(\.id)))
            counters = counters.filter { id, _ in snapshot.items.contains { $0.id == id } }
            let items = snapshot.items
            Task { await CodeIdentities.write(items) }
            WidgetCenter.shared.reloadAllTimelines()
        }
        askAboutEmptied()
    }

    /// "Start empty", and the two other ways out of a vault that can't be opened. `keepingOld` leaves the unreadable file until
    /// codes came in from a backup file or the account.
    func startEmpty(keepingOld: Bool) async -> Bool {
        do {
            try await box.startEmpty(keepingOld: keepingOld)
            snapshot = OtpSnapshot(version: 0, items: [], groups: [], trash: [], fromPass: [], passUserId: nil)
            writtenVersion = nil
            await start()
            return stage == .ready
        } catch {
            // Refused because the key answers again: the codes are there and can be shown.
            await start()
            if stage != .ready { sayFailed(Words.text(for: error)) }
            return false
        }
    }

    // MARK: the list

    /// One of the own codes: those can be changed.
    func item(_ id: String) -> OtpItem? { snapshot.items.first { $0.id == id } }
    /// Also one from Pass: those can only be seen and copied.
    func itemToCopy(_ id: String) -> OtpItem? { item(id) ?? fromPass.first { $0.id == id } }
    func groupName(_ id: String?) -> String? { id.flatMap { id in snapshot.groups.first { $0.id == id }?.name } }

    /// The list in the chosen group and order, favourites first.
    var list: [OtpItem] {
        let inGroup = group == nil ? snapshot.items : snapshot.items.filter { $0.groupId == group }
        return sorted(inGroup)
    }
    var favorites: [OtpItem] { list.filter(\.favorite) }
    var others: [OtpItem] { list.filter { !$0.favorite } }

    func sorted(_ items: [OtpItem]) -> [OtpItem] {
        guard settings.order == .name else { return items }
        return items.sorted { a, b in
            if a.favorite != b.favorite { return a.favorite }
            let order = a.service.localizedStandardCompare(b.service)
            return order == .orderedSame ? a.account.localizedStandardCompare(b.account) == .orderedAscending : order == .orderedAscending
        }
    }

    /// Looks in service, account, note and the name of the group.
    func found(_ text: String) -> [OtpItem] {
        sorted(snapshot.items).filter { Self.matches(text, in: [$0.service, $0.account, $0.note, groupName($0.groupId) ?? ""]) }
    }

    /// The same for the codes from Pass, which only have a service and an account.
    func foundFromPass(_ text: String) -> [OtpItem] {
        fromPass.filter { Self.matches(text, in: [$0.service, $0.account]) }
    }

    private static func matches(_ text: String, in fields: [String]) -> Bool {
        let words = text.split(whereSeparator: \.isWhitespace).map(String.init)
        return !words.isEmpty && words.allSatisfy { word in fields.contains { $0.localizedStandardContains(word) } }
    }

    // MARK: messages

    struct Message: Identifiable {
        let id = UUID()
        let text: String
        var failed = false
        var action: String?
        var run: () -> Void = {}
    }

    func say(_ text: String, action: String? = nil, run: @escaping () -> Void = {}) {
        show(Message(text: text, action: action, run: run), for: action == nil ? 3 : 5)
    }

    func sayFailed(_ text: String, action: String? = nil, run: @escaping () -> Void = {}) {
        show(Message(text: text, failed: true, action: action, run: run), for: 8)
    }

    func closeMessage() { messageTimer?.cancel(); message = nil }

    private func show(_ new: Message, for seconds: Double) {
        messageTimer?.cancel()
        message = new
        AccessibilityNotification.Announcement(new.text).post()
        // Somebody who listens needs time to reach the button.
        let time = new.action != nil && UIAccessibility.isVoiceOverRunning ? 15 : seconds
        messageTimer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(time))
            if !Task.isCancelled { self?.message = nil }
        }
    }

    // MARK: after saving

    /// After "Save code" and after an import with one code: back on the list, the new row tinted.
    func added(_ id: String) {
        settings.firstStartDone = true
        if overAccount != nil {
            // The page under it asks for the six digits now, and the list can't be reached from there.
            overAccount = nil
            if let item = item(id), case .totp = item.options.kind { copy(item) } else { say(String(localized: "Code added")) }
            return
        }
        let ask = !settings.secondCopyShown && backup.lastSavedMs == nil && !syncState.on
        // An import that still waits for its turn goes before it.
        if ask, afterClosing == nil { afterClosing = { [weak self] in self?.settings.secondCopyShown = true; self?.sheet = .secondCopy } }
        sheet = nil
        cover = nil
        tab = .codes
        codesPath = []
        if group != nil, item(id)?.groupId != group { group = nil }
        justAdded = id
        say(String(localized: "Code added"))
        Task {
            try? await Task.sleep(for: .seconds(2))
            if justAdded == id { justAdded = nil }
        }
    }
}
