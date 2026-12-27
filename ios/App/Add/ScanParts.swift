import Foundation
import Observation

/// The one `OtpScan` of the app. A long export comes in parts, and those can arrive by camera, in pictures and as links, so all three
/// feed the same one. The scanner forgets it when it closes.
@MainActor @Observable
final class ScanParts {
    static let shared = ScanParts()

    private(set) var have = 0
    /// 0 when no part of an export is in.
    private(set) var total = 0
    /// The last part belonged to another export than the parts before it.
    private(set) var startedAgain = false
    @ObservationIgnored private var scan = OtpScan()

    /// One text, or several with a line break between them.
    func feed(_ text: String) async -> OtpScanResult? {
        let scan = scan
        guard let result = try? await VaultBox.away({ scan.feed(text: text) }) else { return nil }
        // Forgotten while core was reading: the answer still counts, the parts no longer do.
        guard scan === self.scan else { return result }
        switch result {
        case .part(let newHave, let newTotal):
            startedAgain = total > 0 && Int(newHave) <= have
            have = Int(newHave)
            total = Int(newTotal)
        case .code, .import:
            forget()
        case .seen, .notACode:
            break
        }
        return result
    }

    func forget() {
        scan = OtpScan()
        have = 0
        total = 0
        startedAgain = false
    }
}

/// Whether a code that is not saved yet is on screen, so that a link from another app does not push it away without a question.
@MainActor
enum UnsavedCode {
    private static var owner: UUID?
    static var isOpen: Bool { owner != nil }

    static func set(_ on: Bool, by id: UUID) {
        if on { owner = id } else if owner == id { owner = nil }
    }
}

extension AppModel {
    /// A setup link from another app or from the Camera.
    func takeLink(_ text: String) async {
        // An export waits until the account page closes, so nothing that is open there makes way for it.
        if !accountIsOpen || !text.lowercased().hasPrefix("otpauth-migration") {
            guard await mayCloseSheet() else { return }
        }
        guard let result = await ScanParts.shared.feed(text) else { return }
        // The scanner is open already and shows how many parts are in.
        if case .part = result, case .scan? = cover { return }
        if accountIsOpen {
            switch result {
            case .import, .part: say(String(localized: "Another app wants to add this code."))
            default: break
            }
        }
        take(result, from: .link)
    }
}
