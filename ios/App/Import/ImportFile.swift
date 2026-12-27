import Foundation

/// A file the person chose, read into memory. Nothing of it is written anywhere.
struct ImportFile: Sendable {
    /// The same limit as in core, checked here as early as possible.
    private static let mostBytes = 32 * 1024 * 1024

    let name: String
    let bytes: Data

    /// Cancelling the task also stops a download that is still going on.
    static func read(_ url: URL) async throws -> ImportFile {
        // `cancel` may be called from any thread.
        nonisolated(unsafe) let coordinator = NSFileCoordinator()
        return try await withTaskCancellationHandler {
            try await VaultBox.away { try ImportFile(reading: url, with: coordinator) }
        } onCancel: {
            coordinator.cancel()
        }
    }

    /// Blocks: a file in the cloud may still have to come in.
    private init(reading url: URL, with coordinator: NSFileCoordinator) throws {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        // Before a large file comes in from the cloud for nothing.
        if let size = try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > Self.mostBytes { throw OtpError.TooLarge }
        var refused: NSError?
        var read: Result<Data, Error>?
        coordinator.coordinate(readingItemAt: url, options: [], error: &refused) { place in
            read = Result { try Self.content(of: place) }
        }
        if let refused { throw refused }
        guard let read else { throw CocoaError(.fileReadUnknown) }
        bytes = try read.get()
        name = url.lastPathComponent
    }

    private static func content(of url: URL) throws -> Data {
        if let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > mostBytes { throw OtpError.TooLarge }
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        // Not every place tells the size of a file.
        let data = try handle.read(upToCount: mostBytes + 1) ?? Data()
        if data.count > mostBytes { throw OtpError.TooLarge }
        return data
    }
}
