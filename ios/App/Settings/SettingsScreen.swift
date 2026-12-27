import AuthenticationServices
import SwiftUI

/// The settings tab.
struct SettingsScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.scenePhase) private var phase
    @State private var autoFillIsOn = false

    var body: some View {
        List {
            Section {
                // While the stored session is still read the row of the account waits by itself.
                if app.account.isKnown, app.account.person == nil {
                    signIn
                } else {
                    GateAccountRow { app.open(.account(.home)) }
                }
                // Paused sync has to be within reach too, to turn it off without signing in.
                if app.account.person != nil || app.syncState.on {
                    link(.sync, id: "settings-sync") { CardRow("Sync", value: sync, icon: "arrow.triangle.2.circlepath") }
                }
                // The page of a device that asks to be signed in sends people here.
                if app.account.person != nil {
                    Button { app.open(.account(.approveSignIn)) } label: {
                        HStack(spacing: Space.sm) {
                            CardRow("Sign in a new device", icon: "qrcode.viewfinder")
                            chevron
                        }
                    }
                    .accessibilityIdentifier("settings-new-device")
                }
            }
            Section {
                Button { app.open(.account(.appLock)) } label: {
                    HStack(spacing: Space.sm) {
                        CardRow("App lock", value: onOff(app.account.lockIsOn), icon: "lock.fill")
                        chevron
                    }
                }
                .accessibilityIdentifier("settings-app-lock")
                link(.backup, id: "settings-backup") { CardRow("Backup", value: backup, icon: "clock.arrow.circlepath") }
            } header: { Text("Safety").listText() }
            Section {
                link(.codes, id: "settings-codes") {
                    HStack(spacing: Space.md) {
                        SymbolTile()
                        CardRow("Codes")
                    }
                }
                link(.groups, id: "settings-groups") { CardRow("Groups", value: number(app.snapshot.groups.count), icon: "folder") }
                link(.autoFill, id: "settings-autofill") { CardRow("AutoFill", value: onOff(autoFillIsOn), icon: "rectangle.and.pencil.and.ellipsis") }
                link(.trash, id: "settings-trash") { CardRow("Trash", value: number(app.snapshot.trash.count), icon: "trash") }
            } header: { Text("Codes").listText() }
            Section {
                link(.help, id: "settings-help") { CardRow("Help", icon: "questionmark.circle") }
                link(.about, id: "settings-about") { CardRow("About", icon: "info.circle") }
            } header: { Text("About").listText() }
        }
        .bbList(t)
        .navigationTitle("Settings")
        // Also after coming back from the iPhone's Settings, where AutoFill can be switched as well.
        .task(id: phase) { if phase == .active { autoFillIsOn = await ASCredentialIdentityStore.shared.state().isEnabled } }
    }

    private var signIn: some View {
        Button { app.signIn() } label: {
            HStack(spacing: Space.md) {
                Image(systemName: "person").font(.title2.weight(.medium)).foregroundStyle(t.text)
                    .frame(width: 48, height: 48).background(t.tile, in: Circle()).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Sign in").font(.body.weight(.semibold)).foregroundStyle(t.text)
                    Text("Your codes on your other phone too").font(.subheadline).foregroundStyle(t.textSecondary)
                }
                .multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
                chevron
            }
            .padding(.vertical, 2)
            .contentShape(Rectangle())
            .accessibilityElement(children: .combine)
        }
        .accessibilityIdentifier("settings-sign-in")
    }

    /// The arrow a link brings by itself, for a row that opens a full screen.
    private var chevron: some View {
        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color(.tertiaryLabel)).accessibilityHidden(true)
    }

    private func link<Row: View>(_ route: SettingsRoute, id: String, @ViewBuilder row: () -> Row) -> some View {
        NavigationLink(value: route, label: row).accessibilityIdentifier(id)
    }

    private func onOff(_ on: Bool) -> String { on ? String(localized: "On") : String(localized: "Off") }
    private func number(_ count: Int) -> String? { count == 0 ? nil : count.formatted() }

    private var sync: String {
        guard app.syncState.on else { return String(localized: "Off") }
        if app.account.isKnown, app.account.person == nil || app.syncState.outcome == .signedOut { return String(localized: "Paused") }
        if app.syncState.outcome == .notEnabled { return String(localized: "Off") }
        guard let ms = app.syncState.lastSyncedMs else { return String(localized: "On") }
        return String(localized: "On, \(Words.synced(ms))")
    }

    private var backup: String {
        guard let ms = app.backup.lastSavedMs else { return String(localized: "No backup file yet") }
        return Words.capital(Words.when(ms))
    }
}

/// Our own small symbol in the tile of a settings row.
private struct SymbolTile: View {
    @Environment(\.theme) private var t
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    var body: some View {
        let side = 32 * min(scale, 1.6)
        Image("AppSymbol").renderingMode(.template).resizable().scaledToFit()
            .foregroundStyle(t.textSecondary)
            .frame(width: side * 0.56, height: side * 0.56)
            .frame(width: side, height: side)
            .background(t.tile, in: RoundedRectangle(cornerRadius: side * 0.26, style: .continuous))
            .accessibilityHidden(true)
    }
}
