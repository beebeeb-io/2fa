import SwiftUI

/// From which app.
struct ImportFromScreen: View {
    @Environment(\.theme) private var t
    let onPick: (OtpSource) -> Void
    @State private var sources: [OtpSource] = []
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    var body: some View {
        List {
            Section {
                ForEach(sources, id: \.self) { source in
                    Button { onPick(source) } label: {
                        ItemRow(letter: source.tile.letter, tone: source.tile.tone, service: source.title,
                                account: source == .plainLinks ? String(localized: "otpauth, .txt") : "") {
                            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary)
                                .accessibilityHidden(true)
                        }
                        .alignmentGuide(.listRowSeparatorLeading) { _ in 40 * min(scale, 1.6) + Space.md }
                    }
                    .accessibilityIdentifier("import-from-\(source.id)")
                }
            }
        }
        .bbList(t)
        .navigationTitle(Text("Import from another app")).navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("import-from")
        .task {
            if sources.isEmpty { sources = (try? await VaultBox.away { otpImportSources() }) ?? [] }
        }
    }
}
