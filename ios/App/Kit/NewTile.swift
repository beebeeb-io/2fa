import SwiftUI

/// The tile of a code that is not saved yet and changes while the name is typed. After saving, letter and tone come from core;
/// this follows the same rule, so that the tile stays what it was.
struct NewTile: View {
    let service: String
    let account: String
    var size: CGFloat = 40

    var body: some View { LetterTile(letter: letter, tone: tone, size: size) }

    private var letter: String {
        let first = (service + account).unicodeScalars.first { $0.properties.isAlphabetic || $0.properties.numericType != nil }
        return first.flatMap { $0.properties.uppercaseMapping.first }.map(String.init) ?? "#"
    }

    private var tone: UInt8 {
        let own = service.trimmingCharacters(in: .whitespacesAndNewlines)
        let name = own.isEmpty ? account.trimmingCharacters(in: .whitespacesAndNewlines) : own
        let hash = name.lowercased().utf8.reduce(UInt32(0x811C_9DC5)) { ($0 ^ UInt32($1)) &* 0x0100_0193 }
        return UInt8(hash % 8) + 1
    }
}
