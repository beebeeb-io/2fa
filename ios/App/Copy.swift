import UIKit
import UniformTypeIdentifiers

/// The one way anything secret reaches the clipboard: on this iPhone only, and gone after 30 seconds.
@MainActor
enum Copy {
    static let seconds = 30

    static func put(_ text: String) {
        UIPasteboard.general.setItems(
            [[UTType.utf8PlainText.identifier: text]],
            options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(TimeInterval(seconds))])
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }
}
