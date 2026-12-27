import Foundation

/// The id of this phone, by which sync tells two phones apart. A small file beside the vault, left out of every backup: a phone
/// that went back to an older vault file must not keep its id, or it takes an edit it has not seen for its own. A new id costs
/// nothing. Not a secret. App, AutoFill and widget all ask for it; whoever is first makes it.
enum PhoneId {
    /// For opening the vault: an id that can't be kept now never keeps the codes closed. It then counts for this one time, and
    /// sync sees a phone that is new to it.
    static func current() -> String { (try? read()) ?? otpNewDeviceId() }

    private static func read() throws -> String {
        let file = try place()
        if let known = try stored(in: file) { return known }
        return try make(file)
    }

    /// Before a new vault key is made: the vault then starts again, and so does the id.
    static func forget() throws {
        do { try FileManager.default.removeItem(at: place()) } catch CocoaError.fileNoSuchFile {}
    }

    private static func place() throws -> URL { try AppPlace.vaultFolder().appending(path: "phone-id") }

    /// Nil only when there is no file. A file that can't be read now (before the first unlock) is not a missing one.
    private static func stored(in file: URL) throws -> String? {
        let data: Data
        do {
            data = try Data(contentsOf: file)
        } catch CocoaError.fileReadNoSuchFile {
            return nil
        } catch {
            throw VaultTrouble.phoneLocked
        }
        let id = String(decoding: data, as: UTF8.self)
        if UUID(uuidString: id) != nil { return id }
        // It was read and it is no id: a new one takes its place.
        try forget()
        return nil
    }

    private static func make(_ file: URL) throws -> String {
        let id = otpNewDeviceId()
        var new = file.deletingLastPathComponent().appending(path: "phone-id-\(UUID().uuidString)")
        // Under its own name the file is complete and out of the backup from the first moment on.
        defer { try? FileManager.default.removeItem(at: new) }
        try Data(id.utf8).write(to: new, options: [.withoutOverwriting, .completeFileProtectionUntilFirstUserAuthentication])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try new.setResourceValues(values)
        // Fails when the name is taken, also when another process took it just now.
        let named = renamex_np(new.path, file.path, UInt32(RENAME_EXCL)), reason = errno
        if named == 0 { return id }
        guard reason == EEXIST else { throw POSIXError(POSIXErrorCode(rawValue: reason) ?? .EIO) }
        guard let first = try stored(in: file) else { throw VaultTrouble.phoneLocked }
        return first
    }
}
