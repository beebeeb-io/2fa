import SwiftUI

enum Tone { case neutral, orange, red, green }

private extension Theme {
    func ground(_ tone: Tone) -> Color {
        switch tone { case .neutral: neutralTint; case .orange: orangeTint; case .red: redTint; case .green: greenTint }
    }
    func icon(_ tone: Tone) -> Color {
        switch tone { case .neutral: text; case .orange: orangeText; case .red: redText; case .green: greenText }
    }
}

/// A quiet explanation inside a screen. Orange for a warning: the ground and the icon, never the words.
struct Note: View {
    @Environment(\.theme) private var t
    let text: LocalizedStringResource
    var tone: Tone = .neutral
    var icon = "info.circle"

    init(_ text: LocalizedStringResource, tone: Tone = .neutral, icon: String = "info.circle") {
        self.text = text; self.tone = tone; self.icon = icon
    }

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Space.sm) {
            Image(systemName: icon).foregroundStyle(tone == .neutral ? t.textSecondary : t.icon(tone)).accessibilityHidden(true)
            Text(text).frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
        }
        .font(.subheadline).foregroundStyle(tone == .neutral ? t.textSecondary : t.text)
        .padding(Space.md)
        .background(t.ground(tone), in: RoundedRectangle(cornerRadius: Radius.card))
        .accessibilityElement(children: .combine)
    }
}

/// The error under a field.
struct ErrorLine: View {
    @Environment(\.theme) private var t
    let text: String?
    var body: some View {
        if let text {
            Label { Text(verbatim: text) } icon: { Image(systemName: "exclamationmark.circle") }
                .font(.subheadline).foregroundStyle(t.redText)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier("error")
        }
    }
}

/// The dark pill above the tab bar.
struct MessagePill: View {
    @Environment(\.theme) private var t
    let text: String
    var failed = false
    var action: String? = nil
    var onAction: () -> Void = {}

    var body: some View {
        HStack(spacing: Space.md) {
            Text(verbatim: text).font(.subheadline).foregroundStyle(t.messageText)
                .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
            if let action {
                Button(action: onAction) {
                    Text(verbatim: action).font(.subheadline.weight(.semibold)).foregroundStyle(t.messageText)
                        .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                }
                .buttonStyle(PressStyle()).padding(.vertical, -12).accessibilityIdentifier("message-action")
            }
        }
        .padding(.horizontal, Space.lg).padding(.vertical, 13)
        .background(failed ? t.messageRed : t.message, in: RoundedRectangle(cornerRadius: Radius.pill))
        .shadow(color: .black.opacity(0.15), radius: 8, y: 2)
        .padding(.horizontal, Space.lg)
        .accessibilityElement(children: .contain).accessibilityIdentifier("message")
    }
}
