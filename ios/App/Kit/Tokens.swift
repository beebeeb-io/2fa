import SwiftUI

// The colours and sizes of every Beebeeb iPhone app, light and dark.

extension Color {
    /// 0xRRGGBB, sRGB.
    init(hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 255) / 255, green: Double((hex >> 8) & 255) / 255, blue: Double(hex & 255) / 255)
    }

    /// An opaque colour for light and for dark.
    static func solid(light: UInt32, dark: UInt32) -> Color {
        func ui(_ v: UInt32) -> UIColor {
            UIColor(red: CGFloat((v >> 16) & 255) / 255, green: CGFloat((v >> 8) & 255) / 255, blue: CGFloat(v & 255) / 255, alpha: 1)
        }
        return Color(UIColor { $0.userInterfaceStyle == .dark ? ui(dark) : ui(light) })
    }

    /// oklch(l, c, h in degrees) to sRGB.
    static func oklch(_ l: Double, _ c: Double, _ h: Double, _ a: Double = 1) -> Color {
        let hr = h * .pi / 180
        let la = c * cos(hr), lb = c * sin(hr)
        let l_ = l + 0.3963377774 * la + 0.2158037573 * lb
        let m_ = l - 0.1055613458 * la - 0.0638541728 * lb
        let s_ = l - 0.0894841775 * la - 1.2914855480 * lb
        let (ll, mm, ss) = (l_ * l_ * l_, m_ * m_ * m_, s_ * s_ * s_)
        let r = 4.0767416621 * ll - 3.3077115913 * mm + 0.2309699292 * ss
        let g = -1.2684380046 * ll + 2.6097574011 * mm - 0.3413193965 * ss
        let b = -0.0041960863 * ll - 0.7034186147 * mm + 1.7076147010 * ss
        func enc(_ x: Double) -> Double {
            let v = min(max(x, 0), 1)
            return v <= 0.0031308 ? 12.92 * v : 1.055 * pow(v, 1 / 2.4) - 0.055
        }
        return Color(.sRGB, red: enc(r), green: enc(g), blue: enc(b), opacity: a)
    }
}

struct Theme {
    let dark: Bool
    let bg, card, cardBorder: Color
    let text, textSecondary, textTertiary: Color
    let separator, separatorStrong, tile, selection: Color
    /// Yellow is the one main action and a switch that is on. `accentTextOn` is the ink on it.
    let accent, accentTextOn: Color
    /// Words in red or green read the text token; the plain one is for fills and icons. Orange is for icons only.
    let red, redText, green, greenText, orangeText: Color
    let greenTint, redTint, orangeTint, neutralTint: Color
    /// The dark pill at the bottom, dark in both themes.
    let message, messageText, messageRed: Color

    static func make(dark: Bool) -> Theme {
        Theme(
            dark: dark,
            bg: Color(.systemGroupedBackground), card: Color(.secondarySystemGroupedBackground), cardBorder: Color(.separator),
            text: Color(.label),
            textSecondary: dark ? .oklch(0.78, 0.008, 82) : .oklch(0.38, 0.010, 72),
            textTertiary: dark ? .oklch(0.68, 0.008, 80) : .oklch(0.52, 0.010, 78),
            separator: Color(.separator), separatorStrong: Color(.opaqueSeparator),
            tile: .solid(light: 0xEDEDF0, dark: 0x252527), selection: .solid(light: 0xE9E9EC, dark: 0x3A3A3C),
            accent: .oklch(0.82, 0.17, 84), accentTextOn: .oklch(0.22, 0.01, 70),
            red: .oklch(0.58, 0.21, 25), redText: dark ? .oklch(0.70, 0.19, 25) : .oklch(0.48, 0.19, 25),
            green: dark ? .oklch(0.72, 0.16, 155) : .oklch(0.55, 0.15, 155),
            greenText: dark ? .oklch(0.72, 0.16, 155) : .oklch(0.48, 0.13, 155),
            orangeText: .solid(light: 0xA83A00, dark: 0xFF9F0A),
            greenTint: .solid(light: 0xD6ECE3, dark: 0x20372B), redTint: .solid(light: 0xF9DDDA, dark: 0x4A2422),
            orangeTint: .solid(light: 0xFFF0DC, dark: 0x36250F), neutralTint: .solid(light: 0xE6E6EA, dark: 0x343436),
            message: .solid(light: 0x000000, dark: 0x3A3A3C), messageText: .white, messageRed: .oklch(0.55, 0.20, 25)
        )
    }

    /// The letter and the ground of a tile; `tone` runs from 1 to 8 and comes from core.
    func tone(_ tone: UInt8) -> (letter: Color, ground: Color) {
        let hues: [(light: (Double, Double, Double), dark: (Double, Double, Double))] = [
            ((0.50, 0.17, 255), (0.74, 0.14, 255)), ((0.48, 0.15, 200), (0.74, 0.12, 200)),
            ((0.50, 0.14, 150), (0.74, 0.15, 150)), ((0.50, 0.13, 125), (0.74, 0.14, 125)),
            ((0.52, 0.14, 60), (0.76, 0.14, 60)), ((0.52, 0.19, 25), (0.74, 0.16, 25)),
            ((0.50, 0.20, 345), (0.74, 0.17, 345)), ((0.50, 0.19, 300), (0.74, 0.15, 300)),
        ]
        let v = hues[(Int(max(tone, 1)) - 1) % hues.count]
        return dark
            ? (.oklch(v.dark.0, v.dark.1, v.dark.2), .oklch(0.29, min(v.dark.1 * 0.32, 0.05), v.dark.2))
            : (.oklch(v.light.0, v.light.1, v.light.2), .oklch(0.94, min(v.light.1 * 0.25, 0.04), v.light.2))
    }
}

private struct ThemeKey: EnvironmentKey { static let defaultValue = Theme.make(dark: false) }
extension EnvironmentValues {
    var theme: Theme { get { self[ThemeKey.self] } set { self[ThemeKey.self] = newValue } }
}

/// Gives everything inside the theme of the current colour scheme. Text buttons are ink; yellow stays on fills.
struct Themed<Content: View>: View {
    @Environment(\.colorScheme) private var scheme
    @ViewBuilder var content: () -> Content
    var body: some View {
        let t = Theme.make(dark: scheme == .dark)
        content().environment(\.theme, t).tint(t.text)
    }
}

enum Space { static let xs: CGFloat = 4, sm: CGFloat = 8, md: CGFloat = 12, lg: CGFloat = 16, xl: CGFloat = 24, xxl: CGFloat = 36 }
enum Radius { static let button: CGFloat = 14, field: CGFloat = 14, card: CGFloat = 14, pill: CGFloat = 14 }

/// Rows and small buttons: a little lighter while a finger is on them.
struct PressStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { configuration.label.opacity(configuration.isPressed ? 0.7 : 1) }
}

private struct SectionText: ViewModifier {
    @Environment(\.theme) private var t
    func body(content: Content) -> some View { content.foregroundStyle(t.textSecondary) }
}

extension View {
    /// Header and footer text of a list section: the system's grey is too faint on this ground. Not `sectionText`: the kit has
    /// one too, with colours that this app doesn't set.
    func listText() -> some View { modifier(SectionText()) }
    /// The grouped list of every screen.
    func bbList(_ t: Theme) -> some View { listStyle(.insetGrouped).scrollContentBackground(.hidden).background(t.bg) }
    /// A sheet on the plain ground instead of glass.
    func bbSheet(_ t: Theme) -> some View { presentationBackground(t.bg) }
}

private struct FitLines: ViewModifier {
    @Environment(\.dynamicTypeSize) private var size
    let lines: Int
    func body(content: Content) -> some View { content.lineLimit(size.isAccessibilitySize ? nil : lines) }
}

extension View {
    /// So many lines at the usual text sizes; at the accessibility sizes the text wraps and is never cut.
    func fitLines(_ lines: Int = 1) -> some View { modifier(FitLines(lines: lines)) }
}

/// A row at the usual text sizes, a column at the accessibility sizes.
struct AdaptiveStack<Content: View>: View {
    @Environment(\.dynamicTypeSize) private var size
    var alignment: VerticalAlignment = .center
    var spacing: CGFloat? = nil
    @ViewBuilder var content: () -> Content
    var body: some View {
        if size.isAccessibilitySize {
            VStack(alignment: .leading, spacing: spacing, content: content)
        } else {
            HStack(alignment: alignment, spacing: spacing, content: content)
        }
    }
}
