import SwiftUI

/// How long a text can be. Core cuts off what is longer without a word, so the fields stop there.
enum TextLimit {
    /// The service, the account and the name of a group.
    static let name = 300
    static let note = 2000
}

extension String {
    /// The start of the text, up to so many Unicode code points. Core counts those, and an emoji can be several; it is never cut in two.
    func cut(to limit: Int) -> String {
        guard unicodeScalars.count > limit else { return self }
        var count = 0
        var end = startIndex
        while end < endIndex {
            count += self[end].unicodeScalars.count
            if count > limit { break }
            end = index(after: end)
        }
        return String(self[..<end])
    }
}

extension View {
    /// A text field that stops at its limit, also when a longer text is pasted. The text changes first and is then set back: a field that
    /// refuses the change itself goes on showing what was typed.
    func stops(_ text: Binding<String>, at limit: Int) -> some View {
        onChange(of: text.wrappedValue) { _, new in
            let cut = new.cut(to: limit)
            if cut != new { text.wrappedValue = cut }
        }
    }
}
