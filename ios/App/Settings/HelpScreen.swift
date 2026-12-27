import SwiftUI

extension HelpPage {
    var title: LocalizedStringResource {
        switch self {
        case .notAccepted: "A code isn't accepted"
        case .newPhone: "I have a new phone"
        case .lostPhone: "I lost my phone"
        case .whatWeSee: "What Beebeeb can see"
        }
    }
}

/// The questions.
struct HelpScreen: View {
    @Environment(\.theme) private var t

    var body: some View {
        List {
            ForEach(HelpPage.allCases, id: \.self) { page in
                NavigationLink(value: SettingsRoute.helpPage(page)) { CardRow(page.title) }
                    .accessibilityIdentifier("help-\(page.rawValue)")
            }
        }
        .bbList(t)
        .navigationTitle("Help")
        .navigationBarTitleDisplayMode(.inline)
    }
}
