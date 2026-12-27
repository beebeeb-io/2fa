import Foundation

extension VaultBox {
    /// For AutoFill and the widget: the newest state of the vault, or nil when the app has not made one yet. Only the app may
    /// make a vault and its key.
    func runIfMade<T: Sendable>(_ work: @escaping @Sendable (OtpVault) throws -> T) async throws -> T? {
        guard FileManager.default.fileExists(atPath: try AppPlace.vaultFile().path) else { return nil }
        return try await run { vault in
            _ = try vault.refresh()
            return try work(vault)
        }
    }
}

extension OtpItem {
    var isTimeBased: Bool { if case .totp = options.kind { true } else { false } }
}
