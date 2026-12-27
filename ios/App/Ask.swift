import SwiftUI
import UIKit

/// Questions that can come up over any screen, also over a sheet and over the shared account screens.
@MainActor
enum Ask {
    /// A plain question. False when the person cancels or when nothing can be shown.
    static func yes(_ title: String, _ text: String? = nil, button: String, red: Bool = false, cancel: String = String(localized: "Cancel")) async -> Bool {
        guard let top else { return false }
        return await withCheckedContinuation { done in
            let answer = Answer(done)
            let alert = UIAlertController(title: title, message: text, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: cancel, style: .cancel) { _ in answer.give(false) })
            alert.addAction(UIAlertAction(title: button, style: red ? .destructive : .default) { _ in answer.give(true) })
            top.present(alert, animated: true)
        }
    }

    /// Only the buttons hold it. When the screen under the question goes away and takes the question along, the answer is no.
    private final class Answer {
        private var done: CheckedContinuation<Bool, Never>?
        init(_ done: CheckedContinuation<Bool, Never>) { self.done = done }
        deinit { done?.resume(returning: false) }

        func give(_ yes: Bool) {
            done?.resume(returning: yes)
            done = nil
        }
    }

    /// Something to read, with one button.
    static func tell(_ title: String, _ text: String? = nil) {
        guard let top else { return }
        let alert = UIAlertController(title: title, message: text, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: String(localized: "OK"), style: .default))
        top.present(alert, animated: true)
    }

    private static var top: UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        let windows = scene?.windows.filter { !$0.isHidden && $0.windowLevel == .normal } ?? []
        var top = (windows.first(where: \.isKeyWindow) ?? windows.first)?.rootViewController
        while let next = top?.presentedViewController, !next.isBeingDismissed { top = next }
        return top
    }
}
