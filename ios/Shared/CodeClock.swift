import Foundation
import Observation

/// A code as it is drawn: core's answer with the digits already in groups.
struct LiveCode: Equatable, Sendable {
    let code: OtpCode
    let digits: String
    let nextDigits: String?

    init(_ code: OtpCode) {
        self.code = code
        digits = otpSpaced(code: code.code)
        nextDigits = code.next.map { otpSpaced(code: $0) }
    }
}

/// The time and the codes that belong to it. Ticks once a second, only while a code is on screen (`.watchesCodes(_:)`) and
/// the app is in front.
@MainActor @Observable
final class CodeClock {
    private(set) var now = Date()
    /// Every time-based code by the id of its item.
    private(set) var codes: [String: LiveCode] = [:]

    var nowMs: Int64 { Self.ms(now) }

    @ObservationIgnored private let box: VaultBox
    @ObservationIgnored private var watchers = 0
    @ObservationIgnored private var inFront = true
    @ObservationIgnored private var ticking: Task<Void, Never>?
    @ObservationIgnored private var loading = false
    @ObservationIgnored private var stale = false

    init(box: VaultBox = .shared) { self.box = box }

    func watch() { watchers += 1; update() }
    func unwatch() { watchers = max(0, watchers - 1); update() }
    func setInFront(_ on: Bool) { inFront = on; update() }

    /// After a change in the vault.
    func reload() {
        if loading { stale = true; return }
        loading = true
        Task {
            repeat {
                stale = false
                let at = Self.ms(Date())
                let fresh = try? await box.run { vault in
                    Dictionary(vault.codesAt(nowMs: at).map { ($0.id, LiveCode($0)) }, uniquingKeysWith: { first, _ in first })
                }
                if let fresh { codes = fresh }
            } while stale
            loading = false
        }
    }

    /// Whole seconds until this code ends, never less than 0.
    func secondsLeft(_ code: OtpCode) -> Int {
        max(0, Int((Double(code.validUntilMs - nowMs) / 1000).rounded(.up)))
    }

    /// 1 at the start of the period, 0 at its end.
    func fractionLeft(_ code: OtpCode) -> Double {
        let length = Double(code.validUntilMs - code.validFromMs)
        guard length > 0 else { return 0 }
        return min(1, max(0, Double(code.validUntilMs - nowMs) / length))
    }

    /// Also called on the queues of the vault, so it belongs to no actor.
    nonisolated static func ms(_ date: Date) -> Int64 { Int64((date.timeIntervalSince1970 * 1000).rounded(.down)) }

    private func update() {
        guard watchers > 0, inFront else { ticking?.cancel(); ticking = nil; return }
        guard ticking == nil else { return }
        now = Date()
        reload()
        ticking = Task { [weak self] in
            while !Task.isCancelled {
                // Wakes just after the whole second, so that the seconds and the codes change together.
                let part = Date().timeIntervalSince1970.truncatingRemainder(dividingBy: 1)
                try? await Task.sleep(for: .milliseconds(Int((1 - part) * 1000) + 5))
                guard !Task.isCancelled, let self else { return }
                self.tick()
            }
        }
    }

    private func tick() {
        let before = now
        now = Date()
        let at = nowMs
        // A code ended, or somebody moved the clock of the phone back.
        if now < before || codes.values.contains(where: { $0.code.validUntilMs <= at || $0.code.validFromMs > at }) { reload() }
    }
}
