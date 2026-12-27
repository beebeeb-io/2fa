import SwiftUI

/// One answer, as plain text. It works without internet.
struct HelpPageScreen: View {
    @Environment(\.theme) private var t
    let page: HelpPage

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.xl) {
                Text(page.title).font(.title2.weight(.bold)).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                ForEach(Array(page.parts.enumerated()), id: \.offset) { _, part in
                    VStack(alignment: .leading, spacing: Space.sm) {
                        if let head = part.head {
                            Text(head).font(.headline).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                        }
                        ForEach(Array(part.texts.enumerated()), id: \.offset) { _, text in
                            Text(text).font(.body).foregroundStyle(t.text)
                        }
                    }
                }
            }
            .multilineTextAlignment(.leading).textSelection(.enabled)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(Space.lg)
        }
        .background(Color(.systemBackground))
        .navigationTitle("Help")
        .navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("help-page-\(page.rawValue)")
    }
}

struct HelpPart {
    var head: LocalizedStringResource? = nil
    let texts: [LocalizedStringResource]
}

extension HelpPage {
    var parts: [HelpPart] {
        switch self {
        case .notAccepted: [
            HelpPart(head: "Check the clock of your iPhone", texts: [
                "A code is made from the time. When the clock is half a minute off, the service gets the wrong code.",
                "Open Settings, General, Date & Time, and switch on Set Automatically.",
            ]),
            HelpPart(head: "Use a fresh code", texts: [
                "A code works for a short time, usually 30 seconds. When little time is left, wait for the next one. Most services accept a code only once.",
            ]),
            HelpPart(head: "Check the account", texts: [
                "With two accounts at one service, look at the name under the service. If you set up two-factor authentication there again, the service gave you a new setup key and the old code no longer works. Add the new one and delete the old one.",
            ]),
            HelpPart(head: "Counter codes", texts: [
                "A few services use a counter instead of the time. Tap the refresh icon for the next code. After many codes that were never used, the service may need to set the counter again.",
            ]),
            HelpPart(head: "Still no luck", texts: [
                "Sign in with one of the backup codes the service gave you, or ask the service for help. We can't reset the two-factor authentication of another service.",
            ]),
        ]
        case .newPhone: [
            HelpPart(texts: ["There are two ways to bring your codes along. Keep the old phone until you have seen them on the new one."]),
            HelpPart(head: "With sync", texts: [
                "On the old phone: open Settings, then Sync, and check that it is on and has just synced.",
                "On the new phone: install Beebeeb 2FA and sign in with the same Beebeeb account. Your codes come by themselves.",
            ]),
            HelpPart(head: "With a backup file", texts: [
                "On the old phone: open Settings, then Backup, and make a backup file. Choose a password you will remember.",
                "Send the file to the new phone. There, tap the plus button, choose Restore a backup file, and enter the password.",
            ]),
            HelpPart(head: "A copy of your iPhone is not enough", texts: [
                "A copy in iCloud or on a computer holds only the locked file with your codes. The key stays on the old iPhone. That is on purpose: a copy of your phone can't show your codes to anyone.",
            ]),
            HelpPart(head: "Before you give the old phone away", texts: [
                "Try a code of the new phone at its service. Then erase the old phone.",
            ]),
        ]
        case .lostPhone: [
            HelpPart(head: "Sync was on", texts: [
                "Install Beebeeb 2FA on another phone and sign in to your Beebeeb account. Your codes come back.",
                "Does your Beebeeb account ask for a code that was only on the lost phone? Then use your master key, the 12 words you wrote down.",
            ]),
            HelpPart(head: "You have a backup file", texts: [
                "Install Beebeeb 2FA on another phone, choose Restore a backup file, and enter the password of the file. We can't reset that password.",
            ]),
            HelpPart(head: "You have neither", texts: [
                "Then nobody can bring the codes back, and neither can we. Sign in to each service with the backup codes it gave you, or ask the service to help you.",
            ]),
            HelpPart(head: "Make the lost phone harmless", texts: [
                "Mark it as lost in Apple's Find My, or erase it there. Signing the phone out of your Beebeeb account stops sync, but the codes that are on it stay on it, behind the lock of the phone and App lock.",
                "If somebody may have opened the phone, set up two-factor authentication again at your services, the most important ones first. That gives new setup keys, and the old codes stop working.",
            ]),
        ]
        case .whatWeSee: [
            HelpPart(head: "Without an account", texts: [
                "Nothing. Your codes are made on your iPhone and stay there. The app doesn't tell us which services you use.",
            ]),
            HelpPart(head: "With sync", texts: [
                "Every code and every group is one record. Your iPhone encrypts it before it leaves, with a key we don't have. Per record our server sees four things: a random id, a revision number, a size and the time we stored it.",
                "So we can count how many records you have. We can't see which service one is for, what your account there is called, which group it is in, or whether it is a code or a group. The size is rounded up, so it says little.",
                "When you delete a record, the encrypted text goes at once. Its id, revision and time stay for 30 days, so that your other phone hears of it.",
            ]),
            HelpPart(head: "Your Beebeeb account", texts: [
                "To sign you in and keep the account safe we know more, such as your email address and the devices you signed in on. That is in our privacy policy.",
            ]),
            HelpPart(head: "Your backup file", texts: [
                "We never get it. You choose where it is kept, and it only opens with your password.",
            ]),
            HelpPart(head: "Check it yourself", texts: [
                "The source code of this app is public. You find it under About.",
            ]),
        ]
        }
    }
}
