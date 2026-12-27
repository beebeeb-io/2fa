import BeebeebAccountKit
import SwiftUI

// The only file that knows the shared account package. Everything about the account, the plan and the app lock is drawn and
// decided there; this file passes our name along and gives the rest of the app a few plain words to ask with.

/// The app lock for a process without the app: AutoFill asks it before a code is filled.
@MainActor
enum LockGate {
    private static let lock = AppLock.shared(appGroup: AppPlace.group)

    static var isOn: Bool { lock.settings.on }

    /// True at once when App lock is off.
    static func mayFill(over controller: UIViewController) async -> Bool {
        guard lock.settings.on else { return true }
        return await lock.prove(reason: String(localized: "Fill a code"), over: controller) == .proved
    }
}

#if !APP_EXTENSION

enum GatePage: Hashable, CaseIterable { case home, appLock, plan, password, devices, approveSignIn, deleteAccount }

@MainActor @Observable
final class AccountGate {
    struct Person: Equatable, Sendable {
        let userId: String
        let email: String
        let name: String?
    }

    /// Asked for each time it is needed, never kept.
    struct Session: Sendable {
        let userId: String
        let email: String
        let masterKey: MasterKeyHandle
    }

    fileprivate let client: AccountClient
    @ObservationIgnored private let hooks: Hooks

    private final class Hooks {
        var signedIn: (@MainActor (Session) async -> Void)?
        var signingOut: (@MainActor () async -> Bool)?
    }

    init() {
        let hooks = Hooks()
        self.hooks = hooks
        client = BeebeebAccount.create(
            server: AccountServer(apiOrigin: AppPlace.apiOrigin, allowLocalhost: AppPlace.isLocalServer),
            product: BeebeebProduct(
                id: "twofa",
                name: "2FA",
                icon: Image("AppMark"),
                version: AppPlace.version,
                welcomeText: String(localized: "Your codes, encrypted on this phone."),
                accountIsOptional: true,
                appGroup: AppPlace.group,
                afterSignIn: { session in await hooks.signedIn?(Session(session)) },
                beforeSignOut: { await hooks.signingOut?() ?? true }
            ))
    }

    /// `signingOut` answers false when the person changed their mind; the shared sign-out then stops.
    func connect(signedIn: @escaping @MainActor (Session) async -> Void, signingOut: @escaping @MainActor () async -> Bool) {
        hooks.signedIn = signedIn
        hooks.signingOut = signingOut
    }

    // MARK: who

    /// False for a moment after the start, while the stored session is read.
    var isKnown: Bool { if case .loading = client.state { false } else { true } }

    var person: Person? {
        guard case .signedIn(let profile) = client.state else { return nil }
        return Person(userId: profile.userId, email: profile.email, name: profile.name)
    }

    /// The account is frozen or about to be deleted: `GateAccountBanner` says so.
    var hasNote: Bool {
        guard case .signedIn = client.state else { return false }
        return client.standing != AccountStanding()
    }

    /// Signed out by the person here, not by the server or another device.
    var leftByChoice: Bool { client.state == .signedOut(nil) }

    func session() async -> Session? { await client.session().map { Session($0) } }

    /// Another account is signed in now, or nobody.
    struct OtherAccount: Error {}

    /// A request from core, on the session of the account it was made for or not at all: it holds that account's codes. Throws
    /// `OtherAccount`, or another error when there was no answer.
    func send(_ request: AuthHttpRequest, for userId: String) async throws -> AuthHttpResponse {
        do {
            return try await client.send(request, for: userId)
        } catch let error as AccountKitError where error.code == "account_mismatch" || error.code == "session_refused" {
            throw OtherAccount()
        }
    }

    /// The server no longer accepts our session, for whatever reason. The codes stay and nothing is asked.
    func refused(_ answer: AuthHttpResponse?) {
        if let answer { client.sessionRefused(answer) } else { client.sessionRefused() }
    }

    /// Calls `react` when the codes on the account changed, or may have changed while nobody listened. Goes on until its task is cancelled.
    func whenCodesChange(_ react: () -> Void) async {
        for await signal in client.signals() {
            let isOurs = signal.type == "records.changed" && signal.product == client.product.id
            if signal.isCatchUp || isOurs || signal.type == "products.changed" { react() }
        }
    }

    /// True when the link is for the account. `pendingPage` then says which page it wants.
    func open(_ url: URL) -> Bool { client.open(url) }
    var hasPendingPage: Bool { client.pendingPage != nil }
    /// Nobody signed in: the link that opened the sign-in is not waited for any more.
    func dropPendingLink() { client.dropPendingLink() }

    // MARK: the lock and proving it's you

    var lockIsOn: Bool { client.lock.settings.on }
    var isLocked: Bool { client.lock.isLocked }
    /// The system or the account asks something right now, for us or for the account package. The app is not in front then, although nobody
    /// left it.
    var isAsking: Bool { asks || client.isAsking }
    @ObservationIgnored private var asks = false

    /// The lock's own question, or the phone's screen lock when App lock is off. A phone without either gets a plain question.
    func prove(_ reason: String) async -> Bool {
        asks = true
        let answer = await client.lock.prove(reason: reason)
        asks = false
        switch answer {
        case .proved: return true
        case .refused: return false
        case .unavailable: return await Ask.yes(reason, button: String(localized: "Continue"))
        }
    }

    /// The account's own proof, for what the server only does after it. Nil when the person cancels. Throws `OtherAccount` when the session
    /// is over, or another error when there was no answer.
    func confirmToken(_ reason: String) async throws -> String? {
        asks = true
        defer { asks = false }
        do {
            return try await client.confirm(reason: reason)
        } catch let error as AccountKitError where error.code == "session_refused" || error.code == "account_deleted" {
            throw OtherAccount()
        }
    }
}

private extension AccountGate.Session {
    init(_ session: AccountSession) {
        self.init(userId: session.userId, email: session.email, masterKey: session.masterKey)
    }
}

private extension GatePage {
    var page: AccountPage {
        switch self {
        case .home: .home
        case .appLock: .appLock
        case .plan: .plan
        case .password: .password
        case .devices: .devices
        case .approveSignIn: .approveSignIn
        case .deleteAccount: .deleteAccount
        }
    }

    init(_ page: AccountPage) { self = Self.allCases.first { $0.page == page } ?? .home }
}

// MARK: the shared screens

/// The first screen of the app, or the shared sign-in when somebody asks for it later.
struct GateFirstStart: View {
    enum Start { case welcome, signIn }
    @Environment(AppModel.self) private var app
    var start: Start = .welcome
    /// Shows a close button. Nil on the very first screen.
    var onClose: (() -> Void)? = nil
    /// After signing in, creating an account or choosing to go without one.
    let onDone: () -> Void

    var body: some View {
        BeebeebFirstStart(account: app.account.client, start: start == .welcome ? .welcome : .signIn, onClose: onClose) { _ in onDone() }
    }
}

/// The lock screen over everything when it is time.
struct GateLock<Content: View>: View {
    @Environment(AppModel.self) private var app
    @ViewBuilder var content: () -> Content
    var body: some View { BeebeebLock(account: app.account.client, content: content) }
}

/// The shared account page, or one part of it. It works without an account for the App lock.
struct GateAccountPage: View {
    @Environment(AppModel.self) private var app
    var start: GatePage = .home
    let onClose: () -> Void
    var body: some View { BeebeebAccountPage(account: app.account.client, start: start.page, onClose: onClose) }
}

/// What is wrong with the account itself, above the codes: frozen, or about to be deleted with the way to undo it. Signing in alone does not
/// undo that. Only there while `hasNote`, or an empty row stays in the list.
struct GateAccountBanner: View {
    @Environment(AppModel.self) private var app
    var body: some View { BeebeebAccountBanner(account: app.account.client) { page in app.open(.account(GatePage(page))) } }
}

/// Picture, name and email, for Settings.
struct GateAccountRow: View {
    @Environment(AppModel.self) private var app
    let onOpen: () -> Void
    var body: some View { AccountRow(account: app.account.client, action: onOpen).accessibilityIdentifier("settings-account") }
}

#endif
