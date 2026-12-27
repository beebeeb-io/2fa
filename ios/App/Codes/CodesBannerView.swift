import SwiftUI

/// What a person must know or solve, above the list. Which one is up to `AppModel.banner`.
struct CodesBannerView: View {
    @Environment(AppModel.self) private var app
    let banner: AppModel.CodesBanner

    var body: some View {
        switch banner {
        case .noBackup:
            card("Your codes are only on this phone. Make a backup file, or turn on sync.", icon: "iphone", quiet: true,
                 action: "Back up", id: "banner-backup", onClose: { withAnimation { app.closeBackupBanner() } }) { backUp() }
        case .ownCode:
            card("The code for your Beebeeb account is only in here. If you lose this phone, you need your master key (12 words) to get in. Make a backup file you can reach without this phone.",
                 icon: "exclamationmark.triangle", action: "Make a backup file", id: "banner-own-code") { backUp() }
        case .signInAgain:
            card("Sync is paused: sign in again.", icon: "arrow.triangle.2.circlepath", action: "Sign in", id: "banner-sign-in") {
                app.signIn()
            }
        case .limitReached:
            card("Your account holds 5,000 codes, the most it can. Empty the Trash to sync new ones.", icon: "exclamationmark.triangle",
                 action: "Trash", id: "banner-limit") {
                app.settingsPath = [.trash]
                app.tab = .settings
            }
        case .emptiedElsewhere:
            card("Your codes were removed from your account", icon: "exclamationmark.triangle", action: "Open", id: "banner-emptied") {
                app.open(.emptiedElsewhere)
            }
        case .newMasterKey:
            card("The codes on your account can't be opened here", icon: "exclamationmark.triangle", action: "Open", id: "banner-key") {
                app.open(.newMasterKey)
            }
        }
    }

    private func backUp() { Task { await app.makeBackup() } }

    private func card(_ text: LocalizedStringResource, icon: String, quiet: Bool = false, action: LocalizedStringResource, id: String,
                      onClose: (() -> Void)? = nil, run: @escaping () -> Void) -> some View {
        BannerCard(text: text, icon: icon, quiet: quiet, action: action, id: id, onClose: onClose, run: run)
    }
}

private struct BannerCard: View {
    @Environment(\.theme) private var t
    let text: LocalizedStringResource
    let icon: String
    let quiet: Bool
    let action: LocalizedStringResource
    let id: String
    let onClose: (() -> Void)?
    let run: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: Space.md) {
            Image(systemName: icon).font(.body).foregroundStyle(quiet ? t.textSecondary : t.orangeText)
                .frame(minWidth: 20).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Space.md) {
                Text(text).font(.subheadline).foregroundStyle(t.text)
                    .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
                Button(action: run) {
                    Text(action).font(.subheadline.weight(.semibold)).foregroundStyle(t.text)
                        .padding(.horizontal, 14).padding(.vertical, 6).frame(minHeight: 34)
                        .background(t.dark ? Color.white.opacity(0.14) : t.card, in: RoundedRectangle(cornerRadius: Radius.button))
                        .padding(.vertical, 5).contentShape(Rectangle())
                }
                .buttonStyle(PressStyle()).padding(.vertical, -5)
                .accessibilityIdentifier("\(id)-action")
            }
            if let onClose {
                Button(action: onClose) {
                    Image(systemName: "xmark").font(.subheadline.weight(.medium)).foregroundStyle(t.textSecondary)
                        .frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .buttonStyle(PressStyle()).padding(-12)
                .accessibilityLabel(Text("Close")).accessibilityIdentifier("\(id)-close")
            }
        }
        .padding(Space.lg)
        .background(quiet ? t.tile : t.orangeTint, in: RoundedRectangle(cornerRadius: Radius.card))
        .accessibilityElement(children: .contain).accessibilityIdentifier(id)
    }
}
