import SwiftUI

/// A row of settings and of choices: an icon, a title, a line under it and a value at the end. Put it in a `NavigationLink`
/// or a `Button`; those give the arrow and the tap.
struct CardRow: View {
    @Environment(\.theme) private var t
    let title: LocalizedStringResource
    var sub: LocalizedStringResource? = nil
    var value: String? = nil
    var icon: String? = nil
    var red = false

    init(_ title: LocalizedStringResource, sub: LocalizedStringResource? = nil, value: String? = nil, icon: String? = nil, red: Bool = false) {
        self.title = title; self.sub = sub; self.value = value; self.icon = icon; self.red = red
    }

    var body: some View {
        HStack(spacing: Space.md) {
            if let icon { IconTile(icon: icon, red: red) }
            AdaptiveStack(spacing: Space.sm) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.body).foregroundStyle(red ? t.redText : t.text)
                    if let sub { Text(sub).font(.subheadline).foregroundStyle(t.textSecondary) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if let value { Text(verbatim: value).font(.body).foregroundStyle(t.textSecondary) }
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// An item without its code: for the Trash, the pickers and the import overview.
struct ItemRow<Trailing: View>: View {
    @Environment(\.theme) private var t
    let letter: String
    let tone: UInt8
    let service: String
    let account: String
    var sub: String? = nil
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        HStack(spacing: Space.md) {
            LetterTile(letter: letter, tone: tone)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: service).font(.body).foregroundStyle(t.text).fitLines()
                if !account.isEmpty { Text(verbatim: account).font(.subheadline).foregroundStyle(t.textSecondary).fitLines() }
                if let sub { Text(verbatim: sub).font(.footnote).foregroundStyle(t.textSecondary) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            trailing()
        }
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

extension ItemRow where Trailing == EmptyView {
    init(letter: String, tone: UInt8, service: String, account: String, sub: String? = nil) {
        self.init(letter: letter, tone: tone, service: service, account: account, sub: sub) { EmptyView() }
    }
}

/// The round check of every list where several rows can be chosen.
struct CheckMark: View {
    @Environment(\.theme) private var t
    let on: Bool
    var body: some View {
        Image(systemName: on ? "checkmark.circle.fill" : "circle")
            .symbolRenderingMode(.palette)
            .foregroundStyle(on ? t.bg : t.textTertiary, on ? t.text : t.textTertiary)
            .font(.title3)
            .accessibilityHidden(true)
    }
}

/// A choice as a card: title and one sentence. Used where two ways stand under each other.
struct ChoiceCard: View {
    @Environment(\.theme) private var t
    let icon: String
    let title: LocalizedStringResource
    let text: LocalizedStringResource
    let id: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(alignment: .top, spacing: Space.md) {
                IconTile(icon: icon, size: 38)
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.body.weight(.semibold)).foregroundStyle(t.text)
                    Text(text).font(.subheadline).foregroundStyle(t.textSecondary)
                }
                .multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary)
                    .padding(.top, Space.xs).accessibilityHidden(true)
            }
            .padding(Space.lg)
            .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
            .overlay(RoundedRectangle(cornerRadius: Radius.card).strokeBorder(t.cardBorder, lineWidth: 0.5))
            .contentShape(RoundedRectangle(cornerRadius: Radius.card))
        }
        .buttonStyle(PressStyle())
        .accessibilityElement(children: .combine).accessibilityAddTraits(.isButton)
        .accessibilityIdentifier(id)
    }
}

/// A card with content of its own, in the look of a list section, for screens that are no list.
struct Card<Content: View>: View {
    @Environment(\.theme) private var t
    @ViewBuilder var content: () -> Content
    var body: some View {
        VStack(alignment: .leading, spacing: Space.md, content: content)
            .padding(Space.lg)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
    }
}
