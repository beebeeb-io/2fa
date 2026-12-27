import Foundation
import Security

/// The key of the vault, in the Keychain group the app shares with its extensions. It stays on this device and is readable
/// after the first unlock. Nothing here replaces or removes a key: without it every code is gone.
enum KeyStore {
    enum Found {
        case value(Data)
        /// The Keychain answered that it holds none.
        case missing
        /// Any other answer, for instance before the first unlock. It says nothing about whether there is one.
        case unavailable
    }

    private static let service = "io.beebeeb.twofa.vault"
    private static let account = "vault-key"

    // The first Keychain group in the entitlements is the shared one, so it is the default and needs no name here.
    private static var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: account,
         kSecUseDataProtectionKeychain as String: true]
    }

    static func vaultKey() -> Found {
        var q = query
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: AnyObject?
        switch SecItemCopyMatching(q as CFDictionary, &out) {
        case errSecSuccess:
            guard let data = out as? Data, !data.isEmpty else { return .unavailable }
            return .value(data)
        case errSecItemNotFound: return .missing
        default: return .unavailable
        }
    }

    /// Makes the key once, and with it this phone gets a new id. When another process was first, its key is the one that counts.
    static func makeVaultKey() throws -> Data {
        try PhoneId.forget()
        let key = otpNewVaultKey()
        var q = query
        q[kSecValueData as String] = key
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        switch SecItemAdd(q as CFDictionary, nil) {
        case errSecSuccess: return key
        case errSecDuplicateItem:
            guard case .value(let existing) = vaultKey() else { throw VaultTrouble.phoneLocked }
            return existing
        default: throw VaultTrouble.phoneLocked
        }
    }
}
