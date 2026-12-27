import SwiftUI

/// Why the codes can't be shown.
enum CantOpenReason: Equatable {
    /// The file is here, its key is not.
    case wrongKey
    case damaged
    case newerVersion
    /// The phone can't read the file or the key at this moment.
    case notNow

    init(_ error: Error) {
        switch error as? OtpError {
        case .WrongVaultKey: self = .wrongKey
        case .Damaged: self = .damaged
        case .NewerVersion: self = .newerVersion
        default: self = .notNow
        }
    }
}

/// The vault that can not be opened. Never an empty list: the codes may still be there.
struct CantOpenScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var typeSize
    let reason: CantOpenReason
    @State private var asksToEmpty = false
    @State private var signingIn = false
    @State private var busy = false

    var body: some View {
        ScrollView {
            VStack(spacing: Space.xl) {
                message
                if typeSize.isAccessibilitySize { buttons.padding(.horizontal, Space.lg) }
            }
            .padding(.top, 88).padding(.bottom, Space.lg)
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if !typeSize.isAccessibilitySize {
                buttons.padding(.horizontal, Space.lg).padding(.vertical, Space.sm)
                    .frame(maxWidth: .infinity).background(Color(.systemBackground))
            }
        }
        .background(Color(.systemBackground))
        .accessibilityIdentifier("cant-open")
        .alert("Start empty?", isPresented: $asksToEmpty) {
            Button("Cancel", role: .cancel) {}
            Button("Start empty", role: .destructive) { work { await makeRoom(keepingOld: false) } }
        } message: {
            Text("The unreadable file is removed from this phone. Codes on your account and in backup files stay.")
        }
        // The old file moves aside only after somebody really signed in.
        .onChange(of: signingIn && app.account.person != nil && app.cover == nil) { _, ready in
            if ready { signingIn = false; work { await syncAgain() } }
        }
    }

    @ViewBuilder private var message: some View {
        switch reason {
        case .wrongKey:
            PageMessage(icon: Image(systemName: "lock.fill"), title: "Your codes can't be opened on this phone",
                        text: "This phone was restored from a backup, and the key stayed on the old one. That is on purpose: it keeps a copy of your phone from holding your codes.")
        case .damaged:
            PageMessage(icon: Image(systemName: "doc.text.fill"), title: "The file with your codes is damaged")
        case .newerVersion:
            PageMessage(icon: Image(systemName: "chevron.up"), title: "Update Beebeeb 2FA",
                        text: "Your codes were saved by a newer version of the app.")
        case .notNow:
            PageMessage(icon: Image(systemName: "lock.fill"), title: "Your codes can't be read right now",
                        text: "They are still on this phone.")
        }
    }

    private var buttons: some View {
        VStack(spacing: Space.sm) {
            switch reason {
            case .wrongKey, .damaged:
                // The import moves the unreadable file aside itself, once the backup file has opened.
                MainButton("Restore a backup file", busy: busy, id: "cant-open-restore") {
                    app.settings.firstStartDone = true
                    app.open(.importing(.restore))
                }
                SecondButton("Sign in to sync", id: "cant-open-sign-in") { signIn() }
                    .disabled(busy)
                TextButton("Start empty", red: true, id: "cant-open-empty") { asksToEmpty = true }
                    .disabled(busy)
            case .notNow:
                MainButton("Try again", busy: busy, id: "cant-open-again") { work { await app.start() } }
            case .newerVersion:
                EmptyView()
            }
        }
    }

    private func signIn() {
        if app.account.person != nil { work { await syncAgain() }; return }
        signingIn = true
        app.signIn(forCodes: true)
    }

    private func syncAgain() async {
        if await makeRoom(keepingOld: true) { await app.turnSyncOn() }
    }

    /// Never on a vault that did open meanwhile.
    @discardableResult
    private func makeRoom(keepingOld: Bool) async -> Bool {
        guard app.stage != .ready else { return false }
        app.settings.firstStartDone = true
        return await app.startEmpty(keepingOld: keepingOld)
    }

    private func work(_ body: @escaping @MainActor () async -> Void) {
        guard !busy else { return }
        busy = true
        Task {
            await body()
            busy = false
        }
    }
}
