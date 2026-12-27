import Foundation
import Observation

/// Choices that belong to this iPhone. Nothing secret: no code, no key, no name of a service.
@MainActor @Observable
final class PhoneSettings {
    enum Order: String, CaseIterable, Sendable { case own, name }

    /// Codes read "••• •••" until they are tapped.
    var hideCodes: Bool { didSet { store.set(hideCodes, forKey: Key.hideCodes) } }
    /// The next code under the row in the last 5 seconds.
    var showNext: Bool { didSet { store.set(showNext, forKey: Key.showNext) } }
    /// A tap in the last 5 seconds copies the next code.
    var copyNext: Bool { didSet { store.set(copyNext, forKey: Key.copyNext) } }
    /// The codes from Beebeeb Pass stand under the own ones.
    var fromPass: Bool { didSet { store.set(fromPass, forKey: Key.fromPass) } }
    var order: Order { didSet { store.set(order.rawValue, forKey: Key.order) } }

    var firstStartDone: Bool { didSet { store.set(firstStartDone, forKey: Key.firstStartDone) } }
    /// The sheet after the first code is shown once.
    var secondCopyShown: Bool { didSet { store.set(secondCopyShown, forKey: Key.secondCopyShown) } }
    var backupBannerClosedAt: Date? { didSet { store.set(backupBannerClosedAt, forKey: Key.backupBannerClosedAt) } }
    var backupBannerCodes: Int { didSet { store.set(backupBannerCodes, forKey: Key.backupBannerCodes) } }

    /// Ids of the codes copied last, newest first, at most 5.
    private(set) var copiedLast: [String] { didSet { store.set(copiedLast, forKey: Key.copiedLast) } }

    @ObservationIgnored private let store: UserDefaults

    init(store: UserDefaults = AppPlace.defaults) {
        self.store = store
        hideCodes = store.bool(forKey: Key.hideCodes)
        showNext = store.object(forKey: Key.showNext) as? Bool ?? true
        copyNext = store.bool(forKey: Key.copyNext)
        fromPass = store.object(forKey: Key.fromPass) as? Bool ?? true
        order = store.string(forKey: Key.order).flatMap(Order.init(rawValue:)) ?? .own
        firstStartDone = store.bool(forKey: Key.firstStartDone)
        secondCopyShown = store.bool(forKey: Key.secondCopyShown)
        backupBannerClosedAt = store.object(forKey: Key.backupBannerClosedAt) as? Date
        backupBannerCodes = store.integer(forKey: Key.backupBannerCodes)
        copiedLast = store.stringArray(forKey: Key.copiedLast) ?? []
    }

    func remember(copied id: String) {
        copiedLast = Array(([id] + copiedLast.filter { $0 != id }).prefix(5))
    }

    /// Codes that no longer exist leave no trace here.
    func keepOnly(_ ids: Set<String>) {
        let left = copiedLast.filter(ids.contains)
        if left != copiedLast { copiedLast = left }
    }

    func forgetCopied() { copiedLast = [] }

    private enum Key {
        static let hideCodes = "hide-codes", showNext = "show-next", copyNext = "copy-next", fromPass = "from-pass", order = "order"
        static let firstStartDone = "first-start-done", secondCopyShown = "second-copy-shown"
        static let backupBannerClosedAt = "backup-banner-closed-at", backupBannerCodes = "backup-banner-codes"
        static let copiedLast = "copied-last"
    }
}
