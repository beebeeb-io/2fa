import SwiftUI
import WidgetKit

@main
struct TwoFactorWidgets: WidgetBundle {
    var body: some Widget {
        CodeWidget()
    }
}

/// One code or three, hidden until the app asked who is there.
struct CodeWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: WidgetReveal.kind, intent: ChooseCodes.self, provider: CodeMoments()) { moment in
            Themed { MomentView(moment: moment) }
        }
        .configurationDisplayName("Codes")
        .description("Shows a code after you prove it's you.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

private struct MomentView: View {
    @Environment(\.theme) private var t
    @Environment(\.widgetFamily) private var family
    let moment: Moment

    var body: some View {
        Group {
            switch moment.content {
            case .codes(let slots):
                if family == .systemSmall, let slot = slots.first {
                    // A small widget is one link as a whole.
                    SmallCode(slot: slot).widgetURL(WidgetReveal.link(for: slot.id))
                } else {
                    VStack(spacing: 0) {
                        ForEach(slots) { slot in
                            if slot.id != slots.first?.id {
                                Rectangle().fill(t.separator).frame(height: 0.5).accessibilityHidden(true)
                            }
                            Link(destination: WidgetReveal.link(for: slot.id)) { CodeLine(slot: slot) }
                                .accessibilityIdentifier("widget-code")
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            case .nothing:
                words("No codes yet", "Add them in Beebeeb 2FA.")
            case .trouble:
                words("Your codes can't be read right now", "They are still on this phone.")
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .containerBackground(t.card, for: .widget)
    }

    private func words(_ title: LocalizedStringResource, _ text: LocalizedStringResource) -> some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            Text(title).font(.headline).foregroundStyle(t.text)
            Text(text).font(.subheadline).foregroundStyle(t.textSecondary)
        }
        .minimumScaleFactor(0.7)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

private struct SmallCode: View {
    @Environment(\.theme) private var t
    let slot: Moment.Slot

    var body: some View {
        VStack(alignment: .leading, spacing: Space.sm) {
            HStack {
                WidgetTile(slot: slot, size: 36)
                Spacer(minLength: Space.sm)
                if let shown = slot.shown { TimeLeft(shown: shown) }
            }
            Text(verbatim: slot.service).font(.headline).foregroundStyle(t.text).lineLimit(2).minimumScaleFactor(0.8)
            Spacer(minLength: 0)
            if let shown = slot.shown { ShownDigits(shown: shown, size: 26) } else { ShowCode(wide: true) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("widget-code")
    }
}

private struct CodeLine: View {
    @Environment(\.theme) private var t
    let slot: Moment.Slot

    var body: some View {
        HStack(spacing: Space.md) {
            WidgetTile(slot: slot, size: 30)
            Text(verbatim: slot.service).font(.body).foregroundStyle(t.text).lineLimit(1).minimumScaleFactor(0.8)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let shown = slot.shown {
                ShownDigits(shown: shown, size: 22).layoutPriority(1)
                TimeLeft(shown: shown)
            } else {
                ShowCode().layoutPriority(1)
            }
        }
        .frame(maxHeight: .infinity)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// Looks like a button; the link around it does the work, because only the app can ask who is there.
private struct ShowCode: View {
    @Environment(\.theme) private var t
    @Environment(\.widgetRenderingMode) private var mode
    var wide = false

    var body: some View {
        Text("Show code").font(.subheadline.weight(.medium)).foregroundStyle(t.text).lineLimit(1).minimumScaleFactor(0.8)
            .padding(.horizontal, Space.md).padding(.vertical, 6)
            .frame(maxWidth: wide ? .infinity : nil)
            .background(mode == .fullColor ? t.tile : Color.primary.opacity(0.15), in: RoundedRectangle(cornerRadius: Radius.button))
    }
}

private struct ShownDigits: View {
    @Environment(\.redactionReasons) private var redaction
    let shown: Moment.Shown
    let size: CGFloat

    var body: some View {
        let digits = CodeDigits(CodeFace(look: .digits(shown.digits)), size: size)
        // On a locked iPhone the digits are covered, so they are not read out either.
        if redaction.contains(.privacy) {
            digits.accessibilityLabel(Text("Code hidden"))
        } else {
            digits.accessibilityLabel(Text(verbatim: CodeSpeech.digits(shown.digits)))
        }
    }
}

/// Counts down by itself, without a new entry every second.
private struct TimeLeft: View {
    @Environment(\.theme) private var t
    let shown: Moment.Shown

    var body: some View {
        Text(timerInterval: shown.from...shown.until, countsDown: true, showsHours: false)
            .font(.footnote.weight(.medium)).monospacedDigit().foregroundStyle(t.textSecondary)
            .multilineTextAlignment(.trailing).lineLimit(1).minimumScaleFactor(0.7)
            .frame(width: 38, alignment: .trailing)
    }
}

/// The tile of a service. On a tinted or clear Home Screen iOS keeps only how see-through a colour is, so the ground must be
/// faint there or the letter would disappear in it.
private struct WidgetTile: View {
    @Environment(\.widgetRenderingMode) private var mode
    let slot: Moment.Slot
    let size: CGFloat

    var body: some View {
        if mode == .fullColor {
            LetterTile(letter: slot.letter, tone: slot.tone, size: size)
        } else {
            Text(verbatim: slot.letter).font(.system(size: size * 0.45, weight: .semibold)).foregroundStyle(.primary)
                .frame(width: size, height: size)
                .background(Color.primary.opacity(0.15), in: RoundedRectangle(cornerRadius: size * 0.26, style: .continuous))
                .accessibilityHidden(true)
        }
    }
}
