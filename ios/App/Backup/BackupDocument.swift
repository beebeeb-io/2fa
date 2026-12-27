import SwiftUI
import UniformTypeIdentifiers

extension UTType {
    /// Declared in Info.plist, extension bb2fa.
    static let twoFactorBackup = UTType(exportedAs: "io.beebeeb.twofa.backup")
}

/// The backup file for the system's save screen. The bytes come from core and are locked already.
struct BackupDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.twoFactorBackup] }

    let bytes: Data

    init(bytes: Data) { self.bytes = bytes }

    init(configuration: ReadConfiguration) throws {
        guard let bytes = configuration.file.regularFileContents else { throw CocoaError(.fileReadCorruptFile) }
        self.bytes = bytes
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: bytes)
    }

    /// "Beebeeb 2FA backup 2026-12-22"; the system adds the extension.
    static func name(on date: Date = Date()) -> String {
        let day = DateFormatter()
        day.locale = Locale(identifier: "en_US_POSIX")
        day.calendar = Calendar(identifier: .gregorian)
        day.dateFormat = "yyyy-MM-dd"
        return "Beebeeb 2FA backup \(day.string(from: date))"
    }
}
