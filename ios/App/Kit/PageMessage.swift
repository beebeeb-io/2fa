import SwiftUI

/// The middle of a page that has something to tell instead of a list: a large tile, a title and a sentence.
struct PageMessage<Actions: View>: View {
    @Environment(\.theme) private var t
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1
    let icon: Image
    let title: LocalizedStringResource
    let text: LocalizedStringResource?
    /// On the grey ground of a grouped list the tile is a card.
    let onGrey: Bool
    let actions: () -> Actions

    init(icon: Image, title: LocalizedStringResource, text: LocalizedStringResource? = nil, onGrey: Bool = false,
         @ViewBuilder actions: @escaping () -> Actions) {
        self.icon = icon; self.title = title; self.text = text; self.onGrey = onGrey; self.actions = actions
    }

    var body: some View {
        let side = 72 * min(scale, 1.6)
        VStack(spacing: Space.xl) {
            icon.resizable().scaledToFit().foregroundStyle(t.textSecondary)
                .frame(width: side * 0.46, height: side * 0.46)
                .frame(width: side, height: side)
                .background(onGrey ? t.card : t.tile, in: RoundedRectangle(cornerRadius: side * 0.25, style: .continuous))
                .accessibilityHidden(true)
            VStack(spacing: 6) {
                Text(title).font(.title2.weight(.bold)).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                if let text { Text(text).font(.body).foregroundStyle(t.textSecondary) }
            }
            .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
            actions()
        }
        .padding(.horizontal, Space.xl)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .contain)
    }
}

extension PageMessage where Actions == EmptyView {
    init(icon: Image, title: LocalizedStringResource, text: LocalizedStringResource? = nil, onGrey: Bool = false) {
        self.init(icon: icon, title: title, text: text, onGrey: onGrey) { EmptyView() }
    }
}
