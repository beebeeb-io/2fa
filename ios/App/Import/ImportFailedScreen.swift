import SwiftUI

/// Not recognized, damaged, too large.
struct ImportFailedScreen: View {
    let error: Error
    var restoring = false
    let onAgain: () -> Void

    var body: some View {
        PageScroll {
            PageMessage(icon: Image(systemName: "doc.text.fill"), title: words.title, text: words.text, onGrey: true).padding(.top, 120)
        } bottom: {
            MainButton("Try again", id: "import-again", action: onAgain)
        }
        .navigationTitle(restoring ? Text("Restore") : Text("Import")).navigationBarTitleDisplayMode(.inline)
        .accessibilityElement(children: .contain).accessibilityIdentifier("import-failed")
    }

    private var words: (title: LocalizedStringResource, text: LocalizedStringResource?) {
        switch error {
        case OtpError.NothingFound:
            ("There are no codes in this file.", nil)
        case OtpError.Damaged:
            ("We can't read this file", "This file is damaged.")
        case OtpError.TooLarge:
            ("We can't read this file", "This file is too large to be an export.")
        case OtpError.NewerVersion:
            ("We can't read this file", "This file comes from a newer version than we can read. Update Beebeeb 2FA and try again.")
        case OtpError.NotRecognized:
            ("We can't read this file", "Choose the export of Google Authenticator, Aegis, 2FAS, Ente Auth or Raivo, or a list of otpauth links.")
        default:
            // The file itself could not be fetched or read.
            ("We can't read this file", "Something went wrong. Try again.")
        }
    }
}
