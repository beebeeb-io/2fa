import Foundation

/// What was true about the codes at the moment of signing out, kept until the person has answered whether they stay here.
/// Counts and flags only: no name, no code.
struct Leaving: Codable, Equatable {
    /// Changes that are not on the account yet.
    let waiting: Int
    /// The account holds no copy for certain: sync was off, not open yet, or did not take changes.
    let onlyHere: Bool
    /// The code for the person's own Beebeeb account was in here, and in no backup file.
    let ownCode: Bool
    /// Sync was off, and the account still has the codes of the last sync. `onlyHere` is true then too: another device can have changed them since.
    let copyThere: Bool?
    /// The sync just before signing out got through, so what is known of the account was true at that moment. Empty in what an older version kept.
    let checked: Bool?

    /// `person`: who signs out. Codes that synced with somebody else are not on this account.
    init(_ sync: OtpSyncState, risk: OtpAccountRisk, person: String, checked: Bool) {
        self.checked = checked
        waiting = Int(sync.waiting)
        if case .noOtherCopy = risk { ownCode = true } else { ownCode = false }
        // Turning sync off leaves the codes on the account. Core forgets the time when the account does not have them any more.
        copyThere = !sync.on && sync.lastSyncedMs != nil && sync.userId == person
        guard sync.on, sync.userId == person, sync.lastSyncedMs != nil else { onlyHere = true; return }
        switch sync.outcome {
        case .notEnabled, .readOnly, .keyChanged, .emptiedElsewhere: onlyHere = true
        default: onlyHere = false
        }
    }

    private static let key = "leaving"

    static var last: Leaving? {
        get { AppPlace.defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(Leaving.self, from: $0) } }
        set {
            if let data = newValue.flatMap({ try? JSONEncoder().encode($0) }) {
                AppPlace.defaults.set(data, forKey: key)
            } else {
                AppPlace.defaults.removeObject(forKey: key)
            }
        }
    }
}
