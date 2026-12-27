import SwiftUI

/// The sync page of Settings.
struct SyncScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @State private var busy = false
    @State private var asksOff = false
    @State private var asksRemove = false

    private var isOn: Bool { app.syncState.on }

    var body: some View {
        Group {
            if app.account.person == nil, !isOn { signedOut } else { list }
        }
        .navigationTitle("Sync")
        .navigationBarTitleDisplayMode(.inline)
    }

    // MARK: signed out

    private var signedOut: some View {
        ScrollView {
            VStack(spacing: Space.lg) {
                PageMessage(icon: Image(systemName: "arrow.triangle.2.circlepath"), title: "Your codes on your other phone",
                            text: "Encrypted on this phone before they leave it. We can't read them.", onGrey: true) {
                    MainButton("Sign in or create an account", id: "sync-sign-in") { app.signIn() }
                }
                Text("Codes always work without internet and without signing in.")
                    .font(.footnote).foregroundStyle(t.textSecondary).multilineTextAlignment(.center)
                    .padding(.horizontal, Space.xl)
            }
            .frame(maxWidth: .infinity).padding(.top, 88).padding(.bottom, Space.lg)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(t.bg)
    }

    // MARK: signed in, or signed out by itself

    private var list: some View {
        List {
            card
            Section {
                Toggle(isOn: Binding(get: { isOn && !isNotOpen }, set: { turn($0) })) { Text("Sync").font(.body).foregroundStyle(t.text) }
                    .toggleStyle(.yellow)
                    .disabled(busy || isNotOpen)
                    .accessibilityIdentifier("sync-switch")
            } footer: {
                Text("Codes always work without internet and without signing in.").listText()
            }
            if isOn, !isNotOpen {
                Section {
                    CardRow(lastSynced, value: count(app.snapshot.items.count)).accessibilityIdentifier("sync-last")
                    if !isReadOnly {
                        Button { syncNow() } label: {
                            HStack(spacing: Space.md) {
                                CardRow("Sync now")
                                if app.runner.isRunning { ProgressView() }
                            }
                        }
                        .disabled(busy || app.runner.isRunning || app.account.person == nil)
                        .accessibilityIdentifier("sync-now")
                    }
                }
                Section {
                    Button { asksRemove = true } label: { CardRow("Remove codes from my account", red: true) }
                        .disabled(busy || app.account.person == nil)
                        .accessibilityIdentifier("sync-remove")
                }
            }
            if app.account.person != nil { fromPass }
        }
        .bbList(t)
        .refreshable { await app.refresh() }
        .alert("Turn sync off?", isPresented: $asksOff) {
            Button("Cancel", role: .cancel) {}.accessibilityIdentifier("sync-off-cancel")
            Button("Turn off") { work { await app.turnSyncOff() } }.accessibilityIdentifier("sync-off-yes")
        } message: {
            Text("The codes stay on this phone and on your account. New changes stay here.")
        }
        .alert("Remove your codes from your account?", isPresented: $asksRemove) {
            Button("Cancel", role: .cancel) {}.accessibilityIdentifier("sync-remove-cancel")
            Button("Remove", role: .destructive) { work { _ = await app.removeFromAccount(sendAgain: false) } }
                .accessibilityIdentifier("sync-remove-yes")
        } message: {
            Text("They stay on this phone. Your other phones ask what to do with theirs.")
        }
    }

    private var lastSynced: LocalizedStringResource {
        guard let ms = app.syncState.lastSyncedMs else { return "Not synced yet" }
        return "Last synced: \(Words.synced(ms))"
    }

    private func count(_ count: Int) -> String {
        count == 1 ? String(localized: "1 code") : String(localized: "\(count) codes")
    }

    // MARK: codes from Pass

    /// Beside sync: also there when that is off or not open.
    private var fromPass: some View {
        Section {
            Toggle(isOn: Binding(get: { app.settings.fromPass }, set: { app.readPass($0) })) {
                Text("Codes from Pass").font(.body).foregroundStyle(t.text)
            }
            .toggleStyle(.yellow)
            .accessibilityIdentifier("sync-from-pass")
            if app.settings.fromPass {
                HStack(spacing: Space.md) {
                    CardRow("From Pass", value: passCount).accessibilityIdentifier("sync-pass-count")
                    if app.passRunner.isFirstRead { ProgressView() }
                }
            }
        } footer: {
            Text("Codes you keep in Beebeeb Pass, to see and copy here. You change them in Pass.").listText()
        }
    }

    /// Nothing while the first read runs.
    private var passCount: String? {
        if app.passRunner.isFirstRead { return nil }
        guard app.passRunner.hasRead else { return String(localized: "Not read yet") }
        let codes = app.fromPass.count
        return codes == 0 ? String(localized: "No codes") : count(codes)
    }

    /// Sync is not open for this account.
    private var isNotOpen: Bool {
        if case .notEnabled = app.syncState.outcome { isOn } else { false }
    }

    private var isReadOnly: Bool { if case .readOnly = app.syncState.outcome { true } else { false } }

    // MARK: what a person has to know or solve

    @ViewBuilder private var card: some View {
        if isOn {
            if app.account.isKnown, app.account.person == nil || app.syncState.outcome == .signedOut {
                notice("Sync is paused: sign in again.", action: "Sign in", id: "sync-signed-out") { app.signIn() }
            } else if isNotOpen {
                notice("Sync isn't open for your account yet. Your codes work as always.", id: "sync-not-open")
            } else {
                switch app.syncState.outcome {
                case .readOnly(reason: "account_frozen"):
                    notice("Your account is frozen. Your codes work as always, but changes don't sync until it is opened again.", id: "sync-frozen")
                case .readOnly:
                    notice("Changes don't sync with your plan right now. Your codes stay on your account and on this phone.",
                           action: "See your plan", id: "sync-no-plan") { app.open(.account(.plan)) }
                case .limitReached:
                    notice("Your account holds 5,000 codes, the most it can. Empty the Trash to sync new ones.", orange: true, id: "sync-limit")
                case .keyChanged:
                    notice("The codes on your account can't be opened here", orange: true, action: "Details", id: "sync-key") { app.open(.newMasterKey) }
                case .trouble(code: "offline"):
                    notice("No internet. Codes work as always; changes sync later.", id: "sync-later")
                default:
                    EmptyView()
                }
            }
        }
    }

    private func notice(_ text: LocalizedStringResource, orange: Bool = false, action: LocalizedStringResource? = nil, id: String,
                        onAction: @escaping () -> Void = {}) -> some View {
        Section {
            HStack(alignment: .firstTextBaseline, spacing: Space.md) {
                Image(systemName: orange ? "exclamationmark.triangle" : "info.circle")
                    .foregroundStyle(orange ? t.orangeText : t.textSecondary).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: Space.sm) {
                    Text(text).foregroundStyle(t.text).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier(id)
                    if let action {
                        Button(action: onAction) {
                            Text(action).fontWeight(.semibold).foregroundStyle(t.text)
                                .padding(.horizontal, Space.md).frame(minHeight: 34)
                                .background(t.selection, in: RoundedRectangle(cornerRadius: Radius.button))
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(PressStyle()).accessibilityIdentifier("\(id)-action")
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .font(.subheadline).padding(.vertical, Space.xs)
            .listRowBackground(orange ? t.orangeTint : t.card)
        }
    }

    // MARK: doing it

    private func turn(_ on: Bool) {
        guard on else { asksOff = true; return }
        work {
            guard let person = app.account.person else { app.signIn(); return }
            if let before = app.syncState.userId, before != person.userId, !(app.snapshot.items.isEmpty && app.snapshot.trash.isEmpty) {
                let count = app.codesHere
                let title = count == 1 ? String(localized: "Add this code to \(person.email)?")
                                       : String(localized: "Add these \(count) codes to \(person.email)?")
                guard await Ask.yes(title, String(localized: "They were synced with another account before. After this they are on both."),
                                    button: String(localized: "Add them")) else { return }
            }
            await app.turnSyncOn(person.userId)
        }
    }

    private func syncNow() {
        Task {
            switch await app.runner.run() {
            case .notReached: app.sayFailed(String(localized: "Couldn't reach the server. Check your connection."))
            // The card at the top says it, and nothing is wrong.
            case .done(.trouble(code: "offline")): break
            case .done(.trouble): app.sayFailed(Words.tryAgain)
            // Put off: the server asked for a longer wait, or the codes were busy.
            case .nothing: if isOn, app.account.person != nil { app.sayFailed(Words.tryAgain) }
            case .done: break
            }
        }
    }

    private func work(_ job: @escaping @MainActor () async -> Void) {
        guard !busy else { return }
        busy = true
        Task {
            await job()
            busy = false
        }
    }
}
