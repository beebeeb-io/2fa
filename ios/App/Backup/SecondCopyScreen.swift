import SwiftUI

/// After the first code.
struct SecondCopyScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t

    var body: some View {
        PageScroll {
            VStack(alignment: .leading, spacing: 6) {
                Text("Keep a second copy").font(.title2.weight(.bold)).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                Text("If you lose this phone, you lose your codes.").font(.body).foregroundStyle(t.textSecondary)
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, Space.sm)
            VStack(spacing: Space.md) {
                ChoiceCard(icon: "arrow.triangle.2.circlepath", title: "Sync with a Beebeeb account",
                           text: "On your other phone too, encrypted before it leaves this one.", id: "second-copy-sync", action: sync)
                ChoiceCard(icon: "doc.text.fill", title: "Make a backup file",
                           text: "Locked with a password, no account needed.", id: "second-copy-backup") {
                    Task { await app.makeBackup() }
                }
            }
        } bottom: {
            TextButton("Later", id: "second-copy-later") { app.sheet = nil }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .accessibilityElement(children: .contain).accessibilityIdentifier("second-copy")
    }

    private func sync() {
        guard let person = app.account.person else {
            app.signIn(forCodes: true)
            return
        }
        app.sheet = nil
        if let before = app.syncState.userId, before != person.userId {
            // These codes were synced with another account: the switch over there asks first.
            app.tab = .settings
            app.settingsPath = [.sync]
        } else {
            Task { await app.turnSyncOn() }
        }
    }
}
