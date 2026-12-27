import SwiftUI

/// The backup page of Settings.
struct BackupScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t

    var body: some View {
        List {
            Section {
                status.listRowSeparator(.hidden)
                MainButton("Make a backup file", id: "backup-make") { Task { await app.makeBackup() } }
                    .disabled(app.snapshot.items.isEmpty)
                    .listRowSeparator(.hidden)
            } footer: {
                Text("One file with all your codes, locked with a password you choose. Keep it where you can reach it without this phone.")
                    .font(.footnote).listText()
            }
            Section {
                Button { app.open(.importing(.restore)) } label: {
                    HStack(spacing: Space.sm) {
                        CardRow("Restore a backup file", icon: "clock.arrow.circlepath")
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary)
                            .accessibilityHidden(true)
                    }
                }
                .accessibilityIdentifier("backup-restore")
            }
        }
        .bbList(t)
        .navigationTitle(Text("Backup")).navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("backup")
    }

    private var status: some View {
        HStack(spacing: Space.md) {
            IconTile(icon: "doc.text.fill")
            VStack(alignment: .leading, spacing: 2) {
                if let saved = app.backup.lastSavedMs {
                    Text("Last backup: \(Words.when(saved))").font(.headline).foregroundStyle(t.text)
                    let changed = Int(app.backup.changedSince)
                    if changed > 0 {
                        Text(changed == 1 ? "1 code changed since then." : "\(changed) codes changed since then.")
                            .font(.subheadline).foregroundStyle(t.textSecondary)
                    }
                } else {
                    Text("No backup file yet").font(.headline).foregroundStyle(t.text)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, Space.xs)
        .accessibilityElement(children: .combine).accessibilityIdentifier("backup-status")
    }
}
