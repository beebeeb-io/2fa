import AuthenticationServices
import Foundation

/// Tells iOS which codes exist for which site, so that it can offer one above the keyboard. Holds a site and a name, never a
/// code or a key. A site is known after the person filled that code there once. Counter codes are left out: iOS would make
/// one each time it offers it.
@MainActor
enum CodeIdentities {
    private static var latest: Task<Void, Never>?
    private static let filledKey = "filled-last"

    /// iOS offers one code for a site: the one it was given first. So the code that was filled last goes first. Ids only.
    static func filled(_ id: String) {
        let before = AppPlace.defaults.stringArray(forKey: filledKey) ?? []
        AppPlace.defaults.set(Array(([id] + before.filter { $0 != id }).prefix(50)), forKey: filledKey)
    }

    static func forgetFilled() { AppPlace.defaults.removeObject(forKey: filledKey) }

    /// `items` in the order of the list; the codes that were filled last go before the others. One write after the other, so
    /// that an older list never ends up over a newer one.
    static func write(_ items: [OtpItem]) async {
        let before = latest
        let mine = Task {
            await before?.value
            await replace(with: items)
        }
        latest = mine
        await mine.value
    }

    private static func replace(with items: [OtpItem]) async {
        let store = ASCredentialIdentityStore.shared
        guard await store.state().isEnabled else { return }
        let last = AppPlace.defaults.stringArray(forKey: filledKey) ?? []
        let filled: [OtpItem] = last.compactMap { id in items.first(where: { $0.id == id }) }
        let ordered: [OtpItem] = filled + items.filter { !last.contains($0.id) }
        let identities: [any ASCredentialIdentity] = ordered.filter(\.isTimeBased).flatMap { item in
            item.sites.map { site in
                ASOneTimeCodeCredentialIdentity(
                    serviceIdentifier: ASCredentialServiceIdentifier(identifier: site, type: .domain),
                    label: item.account.isEmpty ? item.service : item.account,
                    recordIdentifier: item.id)
            }
        }
        try? await store.replaceCredentialIdentities(identities)
    }
}
