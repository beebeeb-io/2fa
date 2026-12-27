import SwiftUI

/// What a row or the screen of one code shows right now.
struct CodeFace: Equatable {
    enum Look: Equatable {
        /// The digits, in groups.
        case digits(String)
        /// "••• •••": the person chose to hide codes until they are tapped.
        case hidden(String)
        /// A counter code that was not made yet.
        case notMade
    }
    var look: Look
    /// Only in the last seconds, and when the setting asks for it.
    var next: String? = nil
    /// Nil for a counter code.
    var seconds: Int? = nil
    var fraction: Double = 0
    /// The last 5 seconds.
    var last = false
    /// The number of the counter code that was made last.
    var used: UInt64? = nil
    var copied = false

    static func dots(_ digits: Int) -> String {
        let first = digits == 8 ? 4 : 3
        return String(repeating: "•", count: first) + " " + String(repeating: "•", count: max(1, digits - first))
    }

    /// The face of a time-based code. `live` is nil for a moment after the start: then the dots stand in for it.
    @MainActor
    static func timed(_ live: LiveCode?, digits: UInt8, clock: CodeClock, hidden: Bool = false, showsNext: Bool = false, copied: Bool = false) -> CodeFace {
        guard let live else { return CodeFace(look: .hidden(dots(Int(digits)))) }
        let seconds = clock.secondsLeft(live.code)
        let last = seconds <= 5
        return CodeFace(look: hidden ? .hidden(dots(Int(digits))) : .digits(live.digits),
                        next: last && showsNext && !hidden ? live.nextDigits : nil,
                        seconds: seconds, fraction: clock.fractionLeft(live.code), last: last && !hidden, copied: copied)
    }
}

/// Digits of a code: all equally wide, never jumping, never cut.
struct CodeDigits: View {
    @Environment(\.theme) private var t
    @ScaledMetric private var size: CGFloat
    let face: CodeFace

    /// 30 on a row, 56 on the screen of one code.
    init(_ face: CodeFace, size: CGFloat = 30) {
        self.face = face
        _size = ScaledMetric(wrappedValue: size, relativeTo: .title)
    }

    var body: some View {
        switch face.look {
        case .digits(let text): digits(text, colour: face.last ? t.redText : t.text)
        case .hidden(let text): digits(text, colour: t.textSecondary)
        case .notMade: Text("Tap for a new code").font(.body).foregroundStyle(t.textSecondary)
        }
    }

    private func digits(_ text: String, colour: Color) -> some View {
        Text(verbatim: text)
            .font(.system(size: size, weight: .medium)).monospacedDigit()
            .foregroundStyle(colour)
            .lineLimit(1).minimumScaleFactor(0.4)
            .privacySensitive()
    }
}

enum CodeSpeech {
    /// "482 916" becomes "4 8 2, 9 1 6".
    static func digits(_ text: String) -> String {
        text.split(separator: " ").map { $0.map(String.init).joined(separator: " ") }.joined(separator: ", ")
    }
}
