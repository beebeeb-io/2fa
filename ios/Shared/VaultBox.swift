import Foundation
#if !APP_EXTENSION
import UIKit
#endif

/// What can go wrong around the vault, before core has a say. None of these says anything about the codes: they are still there.
enum VaultTrouble: Error {
    /// The Keychain can't be read now. Trying again later helps.
    case phoneLocked
    case noFolder
    /// The app has not made a vault yet, and only the app may.
    case notMade
}

/// Everything a screen needs to know after a change, read in one go.
struct VaultState: Sendable {
    let snapshot: OtpSnapshot
    let backup: OtpBackupState
    let sync: OtpSyncState
    let risk: OtpAccountRisk

    init(_ vault: OtpVault, email: String?) {
        snapshot = vault.snapshot()
        backup = vault.backupState()
        sync = vault.syncState()
        risk = vault.accountRisk(accountEmail: email)
    }
}

/// The open vault, one per process. Core blocks, so every call goes through a queue here and never runs on the main actor.
/// In the app each call asks iOS for time first: an app that is put to sleep while it holds the lock of the file is ended.
final class VaultBox: @unchecked Sendable {
    static let shared = VaultBox()

    private let queue = DispatchQueue(label: "io.beebeeb.twofa.vault", qos: .userInitiated)
    private let slowQueue = DispatchQueue(label: "io.beebeeb.twofa.vault.slow", qos: .userInitiated, attributes: .concurrent)
    /// Only touched on `queue`.
    private var vault: OtpVault?

    /// Quick work: reading, changing. One after the other, so what is read last is also the newest.
    @MainActor
    func run<T: Sendable>(_ work: @escaping @Sendable (OtpVault) throws -> T) async throws -> T {
        let time = VaultTime()
        defer { time.end() }
        return try await withCheckedThrowingContinuation { done in
            queue.async { done.resume(with: Result { try work(self.opened()) }) }
        }
    }

    /// Slow work (a password, a sync): beside the quick work, so that the codes keep running.
    @MainActor
    func runSlow<T: Sendable>(_ work: @escaping @Sendable (OtpVault) throws -> T) async throws -> T {
        let time = VaultTime()
        defer { time.end() }
        let vault = try await run { $0 }
        return try await Self.slow(on: slowQueue) { try work(vault) }
    }

    /// Slow work of core that needs no vault, like reading an export.
    static func away<T: Sendable>(_ work: @escaping @Sendable () throws -> T) async throws -> T {
        try await slow(on: shared.slowQueue, work)
    }

    private static func slow<T: Sendable>(on queue: DispatchQueue, _ work: @escaping @Sendable () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { done in
            queue.async { done.resume(with: Result { try work() }) }
        }
    }

    private func opened() throws -> OtpVault {
        if let vault { return vault }
        let file = try AppPlace.vaultFile()
        // The key first: a new one brings a new id.
        let key = try key(for: file)
        let opened = try OtpVault.open(path: file.path, key: key, deviceId: PhoneId.current())
        vault = opened
        return opened
    }

    /// The key is made once: by the app, when there is no vault file and the Keychain says that there is no key. Any other
    /// answer is tried again for two seconds and then changes nothing.
    private func key(for file: URL) throws -> Data {
        var tries = 0
        while true {
            tries += 1
            switch KeyStore.vaultKey() {
            case .value(let key): return key
            case .missing:
                // A file whose key is really gone is a phone that was restored from a backup. A new key would not open it.
                if FileManager.default.fileExists(atPath: file.path) { throw OtpError.WrongVaultKey }
                #if APP_EXTENSION
                throw VaultTrouble.notMade
                #else
                return try KeyStore.makeVaultKey()
                #endif
            case .unavailable:
                guard tries < 3 else { throw VaultTrouble.phoneLocked }
                Thread.sleep(forTimeInterval: 1)
            }
        }
    }
}

#if APP_EXTENSION

/// An extension asks for its time around the whole call.
@MainActor
struct VaultTime {
    func end() {}
}

#else

extension VaultBox {
    /// Puts a vault that can't be opened away and starts with an empty one. `keepingOld` leaves the old file beside it until
    /// `dropOld`. Core refuses when the file does open with this key.
    @MainActor
    func startEmpty(keepingOld: Bool) async throws {
        let time = VaultTime()
        defer { time.end() }
        try await withCheckedThrowingContinuation { (done: CheckedContinuation<Void, Error>) in
            queue.async { done.resume(with: Result { try self.startOver(keepingOld: keepingOld) }) }
        }
    }

    /// The unreadable files are no longer needed: the codes came in from a backup file or the account, or the person wants
    /// everything gone. Core numbers the second one and later: `.unreadable-2`.
    func dropOld() {
        queue.async {
            guard let file = try? AppPlace.vaultFile() else { return }
            let folder = file.deletingLastPathComponent(), start = file.lastPathComponent + ".unreadable"
            for name in (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? [] where name.hasPrefix(start) {
                try? FileManager.default.removeItem(at: folder.appending(path: name))
            }
        }
    }

    private func startOver(keepingOld: Bool) throws {
        let file = try AppPlace.vaultFile()
        let key: Data
        switch KeyStore.vaultKey() {
        case .value(let found): key = found
        // The one time a key is made beside a file: the old one is gone and the person chose to go on without it.
        case .missing: key = try KeyStore.makeVaultKey()
        case .unavailable: throw VaultTrouble.phoneLocked
        }
        vault = nil
        vault = try otpStartOver(path: file.path, key: key, deviceId: PhoneId.current(), keepOld: keepingOld)
    }
}

/// Time from iOS to finish when the app leaves the front. Asked for before the file is touched.
@MainActor
final class VaultTime {
    private var id = UIBackgroundTaskIdentifier.invalid

    init() { id = UIApplication.shared.beginBackgroundTask(withName: "vault") { [weak self] in self?.end() } }

    func end() {
        guard id != .invalid else { return }
        UIApplication.shared.endBackgroundTask(id)
        id = .invalid
    }
}

#endif
