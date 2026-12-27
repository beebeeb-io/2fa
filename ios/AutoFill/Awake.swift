import Foundation

/// Keeps the extension running until `work` is done. iOS ends a process that goes to sleep while it holds the lock of the
/// vault file, and an extension goes to sleep as soon as its sheet is gone.
enum Awake {
    static func run<T: Sendable>(_ work: @escaping @Sendable () async throws -> T) async throws -> T {
        let ended = DispatchSemaphore(value: 0)
        return try await withCheckedThrowingContinuation { (done: CheckedContinuation<T, Error>) in
            let start = Start()
            ProcessInfo.processInfo.performExpiringActivity(withReason: "Saving to the vault") { expired in
                if expired {
                    // Called first with true: there is no time at all. Called again later: the time is up, let go.
                    if start.take() { done.resume(throwing: CancellationError()) } else { ended.signal() }
                    return
                }
                guard start.take() else { return }
                Task {
                    do { done.resume(returning: try await work()) } catch { done.resume(throwing: error) }
                    ended.signal()
                }
                ended.wait()
            }
        }
    }

    /// True once.
    private final class Start: @unchecked Sendable {
        private let lock = NSLock()
        private var taken = false
        func take() -> Bool { lock.withLock { defer { taken = true }; return !taken } }
    }
}
