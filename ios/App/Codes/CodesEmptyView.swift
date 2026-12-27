import SwiftUI

/// Before the first code: scan one, or bring codes in from somewhere else.
struct CodesEmptyView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        List {
            if app.account.hasNote {
                Section { GateAccountBanner().clearRow() }
            }
            if let banner = app.banner {
                Section { CodesBannerView(banner: banner).clearRow() }
            }
            Section {
                PageMessage(icon: Image("AppSymbol"), title: isGetting ? "Getting your codes…" : "No codes yet",
                            text: "Scan the QR code a service shows when you turn on two-factor authentication.", onGrey: true) {
                    MainButton("Scan a QR code", id: "empty-scan") { app.open(.scan(.add)) }
                        .frame(maxWidth: typeSize.isAccessibilitySize ? .infinity : 220)
                }
                .padding(.vertical, Space.xl)
                .clearRow()
            }
            Section {
                row("Import from another app", sub: "Google Authenticator, Aegis, 2FAS and more", icon: "square.and.arrow.down", id: "empty-import") {
                    app.open(.importing(.choose))
                }
                row("Restore a backup file", sub: "Made with Beebeeb 2FA", icon: "clock.arrow.circlepath", id: "empty-restore") {
                    app.open(.importing(.restore))
                }
            }
            .listRowBackground(t.card)
            if app.account.isKnown, app.account.person == nil, app.banner != .signInAgain {
                Section {
                    TextButton("Sign in to get your codes from your other phone", id: "empty-sign-in") { app.signIn(forCodes: true) }
                        .clearRow()
                }
            }
        }
        .bbList(t)
        .refreshable { await app.refresh() }
    }

    /// The first sync or the first read of Pass after signing in.
    private var isGetting: Bool { isSyncingFirst || app.passRunner.isFirstRead }

    /// The first sync: nothing came from the account yet, and no sync said why not. The time alone is no sign: it is also
    /// empty when the codes there can't be opened.
    private var isSyncingFirst: Bool {
        let sync = app.syncState
        guard app.account.person != nil, sync.on, sync.lastSyncedMs == nil, app.runner.isRunning else { return false }
        switch sync.outcome {
        case .trouble, nil: return true
        default: return false
        }
    }

    private func row(_ title: LocalizedStringResource, sub: LocalizedStringResource, icon: String, id: String,
                     action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: Space.sm) {
                CardRow(title, sub: sub, icon: icon)
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary).accessibilityHidden(true)
            }
        }
        .accessibilityIdentifier(id)
    }
}

private extension View {
    func clearRow() -> some View {
        listRowInsets(EdgeInsets()).listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
}
