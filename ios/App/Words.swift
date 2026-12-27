import Foundation

/// What a person reads when something can't be done. Never a code of ours, never a detail that helps nobody.
enum Words {
    static let tryAgain = String(localized: "Something went wrong. Try again.")

    static func text(for error: Error) -> String {
        guard let error = error as? OtpError else {
            return error is VaultTrouble ? String(localized: "Your codes can't be opened right now. Unlock your iPhone and try again.") : tryAgain
        }
        switch error {
        case .BadKey: return String(localized: "This is not a setup key. It has only the letters A to Z and the digits 2 to 7.")
        case .BadLink: return String(localized: "This QR code is not for two-factor codes.")
        case .UnsupportedKind, .UnsupportedOptions: return String(localized: "This service uses a kind of code we can't make.")
        case .NameMissing: return String(localized: "Fill in the name of the service.")
        case .AlreadyHere: return String(localized: "You already have this code")
        case .GroupExists: return String(localized: "You already have a group with this name.")
        case .NotFound: return String(localized: "This code is no longer here.")
        case .WrongVaultKey: return String(localized: "Your codes can't be opened on this phone")
        case .Damaged: return String(localized: "This file is damaged.")
        // A file, and also a code or a group that was made here and changed on another phone since.
        case .NewerVersion: return String(localized: "This was saved by a newer version of the app. Update Beebeeb 2FA and try again.")
        case .Storage: return String(localized: "This iPhone couldn't save the change. Check that there is space left.")
        case .NeedsPassword, .WrongPassword: return String(localized: "That password doesn't open this file.")
        case .WeakPassword: return String(localized: "Choose a longer password.")
        case .NotRecognized: return String(localized: "We can't read this file")
        case .TooLarge: return String(localized: "This file is too large to be an export.")
        case .NothingFound: return String(localized: "There are no codes in this file.")
        case .TooMany: return String(localized: "Not saved. 5,000 codes is the most.")
        case .SyncBusy, .SyncOff, .SyncFirst, .Internal: return tryAgain
        }
    }

    static func text(for reason: OtpNotACode) -> String {
        switch reason {
        case .otherQrCode: String(localized: "This QR code is not for two-factor codes.")
        case .unsupportedKind: String(localized: "This service uses a kind of code we can't make.")
        case .badKey: String(localized: "The setup key in this QR code is damaged.")
        case .newerExport: String(localized: "This export comes from a newer Google Authenticator. Update Beebeeb 2FA and try again.")
        }
    }

    /// "today, 14:20", "yesterday, 09:12", "12 Oct 2026, 09:12".
    static func when(_ ms: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(ms) / 1000)
        let time = date.formatted(date: .omitted, time: .shortened)
        if Calendar.current.isDateInToday(date) { return String(localized: "today, \(time)") }
        if Calendar.current.isDateInYesterday(date) { return String(localized: "yesterday, \(time)") }
        return "\(day(ms)), \(time)"
    }

    /// "12 Oct 2026".
    static func day(_ ms: Int64) -> String {
        Date(timeIntervalSince1970: Double(ms) / 1000).formatted(.dateTime.day().month(.abbreviated).year())
    }
}
