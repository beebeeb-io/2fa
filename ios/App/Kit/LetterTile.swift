import SwiftUI

/// The tile of a service: one letter in one of eight tones. Letter and tone come from core, so they are the same on every phone.
struct LetterTile: View {
    @Environment(\.theme) private var t
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1
    let letter: String
    let tone: UInt8
    var size: CGFloat = 40

    var body: some View {
        let side = size * min(scale, 1.6)
        let colours = t.tone(tone)
        Text(verbatim: letter)
            .font(.system(size: side * 0.45, weight: .semibold))
            .foregroundStyle(colours.letter)
            .frame(width: side, height: side)
            .background(colours.ground, in: RoundedRectangle(cornerRadius: side * 0.26, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// A grey tile with a symbol, for settings rows and choices.
struct IconTile: View {
    @Environment(\.theme) private var t
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1
    let icon: String
    var size: CGFloat = 32
    var red = false

    var body: some View {
        let side = size * min(scale, 1.6)
        Image(systemName: icon)
            .font(.system(size: side * 0.48, weight: .medium))
            .foregroundStyle(red ? t.redText : t.textSecondary)
            .frame(width: side, height: side)
            .background(red ? t.redTint : t.tile, in: RoundedRectangle(cornerRadius: side * 0.26, style: .continuous))
            .accessibilityHidden(true)
    }
}
