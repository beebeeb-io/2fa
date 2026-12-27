import Foundation

/// Where this app lives: its app group, its server and its files.
enum AppPlace {
    static let group = info("BBAppGroup") ?? "group.io.beebeeb.twofa"
    /// Scheme and host, without a path.
    static let apiOrigin = info("BBApiOrigin") ?? "https://api.beebeeb.io"
    /// A server on the developer's own machine. Never in the real app: its address is https.
    static let isLocalServer = apiOrigin.hasPrefix("http://")
    static let version = info("CFBundleShortVersionString") ?? "1.1.0"

    static var defaults: UserDefaults { UserDefaults(suiteName: group) ?? .standard }

    /// The folder of the vault file, made when it is missing. Readable after the first unlock of the phone, so that the widget and
    /// AutoFill can open it. It stays in the phone's backup on purpose: the file is locked with a key that never leaves this
    /// iPhone. The same iPhone gets both back; on another one the file does not open. Only the id of this phone stays out (`PhoneId`).
    static func vaultFolder() throws -> URL {
        let files = FileManager.default
        guard let root = files.containerURL(forSecurityApplicationGroupIdentifier: group) else { throw VaultTrouble.noFolder }
        let folder = root.appending(path: "Vault", directoryHint: .isDirectory)
        let protection: [FileAttributeKey: Any] = [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        if !files.fileExists(atPath: folder.path) {
            try files.createDirectory(at: folder, withIntermediateDirectories: true, attributes: protection)
        }
        return folder
    }

    static func vaultFile() throws -> URL { try vaultFolder().appending(path: "codes.bb2fa-vault") }

    private static func info(_ key: String) -> String? {
        (Bundle.main.object(forInfoDictionaryKey: key) as? String).flatMap { $0.isEmpty ? nil : $0 }
    }
}
