import SwiftUI

/// The words of the import, per app and per reason.
extension OtpSource {
    var title: String {
        switch self {
        case .googleAuthenticator: String(localized: "Google Authenticator")
        case .aegis: String(localized: "Aegis")
        case .twoFas: String(localized: "2FAS")
        case .enteAuth: String(localized: "Ente Auth")
        case .raivo: String(localized: "Raivo")
        case .plainLinks: String(localized: "A list of links")
        case .beebeebBackup: String(localized: "Beebeeb 2FA backup file")
        }
    }

    /// A letter instead of a logo.
    var tile: (letter: String, tone: UInt8) {
        switch self {
        case .googleAuthenticator: ("G", 1)
        case .aegis: ("A", 2)
        case .twoFas: ("2", 6)
        case .enteAuth: ("E", 8)
        case .raivo: ("R", 7)
        case .plainLinks: ("L", 3)
        case .beebeebBackup: ("B", 5)
        }
    }

    var id: String {
        switch self {
        case .googleAuthenticator: "google"
        case .aegis: "aegis"
        case .twoFas: "2fas"
        case .enteAuth: "ente"
        case .raivo: "raivo"
        case .plainLinks: "links"
        case .beebeebBackup: "beebeeb"
        }
    }

    /// How to get the export out of that app.
    var steps: [LocalizedStringResource] {
        switch self {
        case .googleAuthenticator:
            ["Open Google Authenticator. Tap the menu, then Transfer accounts, then Export accounts. Some versions say Transfer codes and Export codes.",
             "Choose your codes and tap Next. With many codes it shows more than one QR code.",
             "On another phone: scan the QR codes here. On this iPhone: take a screenshot of each QR code and choose those pictures."]
        case .aegis:
            ["Open Aegis. Tap the three dots, then Settings, then Import & Export, then Export.",
             "Keep the format Aegis (.JSON) and save the file.",
             "Is the app on another phone? Send the file to this one."]
        case .twoFas:
            ["Open 2FAS. Go to Settings, then 2FAS Backup, then Export.",
             "Set a password if you like, and save the .2fas file.",
             "Is the app on another phone? Send the file to this one."]
        case .enteAuth:
            ["Open Ente Auth. Go to Settings, then Data, then Export codes.",
             "Choose Encrypted or Plain text, not HTML, and save the file.",
             "Is the app on another phone? Send the file to this one."]
        case .raivo:
            ["Open Raivo. Go to Settings, then Export OTPs to ZIP archive.",
             "Save the .zip file. You don't need to unpack it.",
             "Is the app on another phone? Send the file to this one."]
        case .plainLinks:
            ["A text file with one otpauth:// link on each line."]
        case .beebeebBackup:
            []
        }
    }

    /// Which password the file wants.
    var passwordHint: LocalizedStringResource {
        switch self {
        case .aegis: "Use the password of Aegis, or the separate password for exports if you set one."
        case .enteAuth: "Use the password you set when you made this file. It is not the password of your Ente account."
        case .raivo: "Use the master password of Raivo, not the passcode."
        case .beebeebBackup: "The password you chose when you made this backup."
        case .twoFas, .googleAuthenticator, .plainLinks: "Use the password you set when you made this file."
        }
    }
}

extension OtpSkipReason {
    var text: LocalizedStringResource {
        switch self {
        case .steamCode: "Steam code: Steam uses its own kind."
        case .unknownKind: "We don't know this kind of code, or its line is damaged."
        case .unknownAlgorithm: "Uses an algorithm we don't support."
        case .noKey: "Has no setup key."
        case .badKey: "The setup key is damaged."
        case .digitsNotSupported: "Has a number of digits we don't support."
        case .deletedThere: "Was deleted in that app."
        }
    }
}
