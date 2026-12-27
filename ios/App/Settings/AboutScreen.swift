import SwiftUI

/// About the app.
struct AboutScreen: View {
    @Environment(\.theme) private var t

    var body: some View {
        List {
            Section {
                VStack(spacing: Space.md) {
                    AppMark(size: 72)
                    Text(verbatim: "Beebeeb 2FA").font(.title2.weight(.bold)).foregroundStyle(t.text)
                    Text("Version \(AppPlace.version)").font(.subheadline).foregroundStyle(t.textSecondary)
                }
                .frame(maxWidth: .infinity).padding(.vertical, Space.lg)
                .accessibilityElement(children: .combine).accessibilityIdentifier("about-version")
                .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            }
            Section {
                web("Source code", "https://github.com/beebeeb-io/2fa", icon: "chevron.left.forwardslash.chevron.right", id: "about-source")
                web("Security", "https://beebeeb.io/security", icon: "shield", id: "about-security")
                NavigationLink { LicensesScreen() } label: { CardRow("Licenses", icon: "doc.text.fill") }.accessibilityIdentifier("about-licenses")
                web("Privacy", "https://beebeeb.io/privacy", icon: "lock.fill", id: "about-privacy")
                web("Terms", "https://beebeeb.io/terms", icon: "list.bullet", id: "about-terms")
            } footer: {
                Text("Made in Europe by Initlabs B.V.").listText()
                    .frame(maxWidth: .infinity).multilineTextAlignment(.center).padding(.top, Space.lg)
            }
        }
        .bbList(t)
        .navigationTitle("About")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func web(_ title: LocalizedStringResource, _ address: String, icon: String, id: String) -> some View {
        WebRow(title: title, address: address, icon: icon, id: id)
    }
}

/// A row that opens a page in the browser.
struct WebRow: View {
    @Environment(\.theme) private var t
    let title: LocalizedStringResource
    let address: String
    var icon: String? = nil
    let id: String

    var body: some View {
        Link(destination: URL(string: address)!) {
            HStack(spacing: Space.sm) {
                CardRow(title, icon: icon)
                Image(systemName: "arrow.up.right.square").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary).accessibilityHidden(true)
            }
        }
        .accessibilityHint(Text("Opens in your browser"))
        .accessibilityIdentifier(id)
    }
}
