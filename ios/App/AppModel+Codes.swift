import SwiftUI
import WidgetKit

/// A counter code that was made while the app is open.
struct MadeCode: Equatable {
    let live: LiveCode
    /// The number that was used for it.
    let used: UInt64
    let at: Date
    /// It is on the screen, and a tap copies it, for 2 minutes, or 30 seconds when codes are hidden. `now` can be a little before the code was
    /// made: the clock of the screen goes on once a second. When somebody sets the clock back further than that, the code is gone.
    func stands(at now: Date, hide: Bool) -> Bool { now >= at.addingTimeInterval(-2) && now < at.addingTimeInterval(hide ? 30 : 120) }
}

extension AppModel {
    // MARK: what a row shows

    func isHidden(_ item: OtpItem) -> Bool {
        guard settings.hideCodes else { return false }
        return (shownUntil[item.id] ?? 0) <= clock.nowMs
    }

    /// The code of this item right now, for a row and for its own screen.
    func face(_ item: OtpItem) -> CodeFace {
        let copied = copiedId == item.id
        guard case .hotp = item.options.kind else {
            return .timed(clock.codes[item.id], digits: item.options.digits, clock: clock, hidden: isHidden(item),
                          showsNext: settings.showNext, copied: copied)
        }
        guard let made = shown(item) else { return CodeFace(look: .notMade, copied: copied) }
        return CodeFace(look: .digits(made.live.digits), used: made.used, copied: copied)
    }

    /// The counter code that stands on the screen for this item. What is shown is what a tap copies, so both look at the clock of the screen,
    /// which goes on every second.
    private func shown(_ item: OtpItem) -> MadeCode? {
        guard let made = counters[item.id], !isHidden(item), made.stands(at: clock.now, hide: settings.hideCodes) else { return nil }
        return made
    }

    /// A counter code has no end, so with "Hide codes until tapped" a tap shows it for half a minute.
    private func showForAWhile(_ id: String) {
        if settings.hideCodes { shownUntil[id] = CodeClock.ms(Date()) + 30_000 }
    }

    // MARK: copying

    /// A tap on a row, "Copy code" in its menu, and the main button of its own screen.
    func copy(_ item: OtpItem) {
        if case .hotp = item.options.kind {
            if let made = shown(item) {
                putOnClipboard(made.live.code.code, of: item)
                say(String(localized: "Copied"))
            } else {
                Task { await makeCounterCode(item) }
            }
            return
        }
        // A code that ended while the app was away is never copied: core is asked again.
        guard let live = clock.codes[item.id], live.code.validUntilMs > CodeClock.ms(Date()) else {
            Task { await copyFresh(item) }
            return
        }
        copy(live.code, of: item)
    }

    /// The refresh icon of a counter code: always the next one.
    func makeCounterCode(_ item: OtpItem) async {
        let id = item.id
        guard case .hotp = (self.item(id) ?? item).options.kind, makingCounters.insert(id).inserted else { return }
        defer { makingCounters.remove(id) }
        do {
            let (live, used) = try await change { vault -> (LiveCode, UInt64) in
                let live = LiveCode(try vault.nextCounterCode(id: id))
                // AutoFill or a sync can have moved the counter on, so the number comes from the vault: it holds the next one by now.
                guard case .hotp(let next)? = vault.snapshot().items.first(where: { $0.id == id })?.options.kind, next > 0 else { return (live, 0) }
                return (live, next - 1)
            }
            showForAWhile(id)
            counters[id] = MadeCode(live: live, used: used, at: Date())
            putOnClipboard(live.code.code, of: item)
            say(String(localized: "Copied"))
        } catch {
            sayFailed(Words.text(for: error))
        }
    }

    private func copyFresh(_ item: OtpItem) async {
        let id = item.id
        guard let code = try? await box.run({ try $0.codeAt(id: id, nowMs: CodeClock.ms(Date())) }) else { return }
        clock.reload()
        copy(code, of: item)
    }

    private func copy(_ code: OtpCode, of item: OtpItem) {
        let left = max(1, Int((Double(code.validUntilMs - CodeClock.ms(Date())) / 1000).rounded(.up)))
        if settings.hideCodes { shownUntil[item.id] = code.validUntilMs }
        if settings.copyNext, left <= 5, let next = code.next {
            putOnClipboard(next, of: item)
            say(left == 1 ? String(localized: "Copied the next code, valid in 1 second.")
                          : String(localized: "Copied the next code, valid in \(left) seconds."))
        } else {
            putOnClipboard(code.code, of: item)
            say(String(localized: "Copied. The clipboard is emptied in 30 seconds."))
        }
    }

    private func putOnClipboard(_ digits: String, of item: OtpItem) {
        Copy.put(digits)
        settings.remember(copied: item.id)
        copiedId = item.id
        copiedTimer?.cancel()
        copiedTimer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(2))
            if !Task.isCancelled { self?.copiedId = nil }
        }
    }

    // MARK: changing

    func setFavorite(_ item: OtpItem, _ on: Bool) async {
        let id = item.id
        await tryChange { try $0.setFavorite(id: id, on: on) }
    }

    /// No question: the message has Undo.
    func moveToTrash(_ ids: [String]) async {
        guard let first = ids.first else { return }
        let name = item(first)?.service ?? ""
        guard await tryChange({ try $0.moveToTrash(ids: ids) }) else { return }
        // The screen of a code that is gone closes.
        codesPath.removeAll { if case .detail(let id) = $0 { ids.contains(id) } else { false } }
        searchPath.removeAll { if case .detail(let id) = $0 { ids.contains(id) } else { false } }
        say(ids.count == 1 ? String(localized: "Moved “\(name)” to Trash") : String(localized: "Moved \(ids.count) codes to Trash"),
            action: String(localized: "Undo")) { [weak self] in
            self?.closeMessage()
            Task { await self?.restore(ids) }
        }
    }

    func restore(_ ids: [String]) async { await tryChange { try $0.restore(ids: ids) } }

    /// After its own question on the Trash screen. Only the codes it was about: a sync can put another one in the Trash meanwhile.
    func deleteForever(_ ids: [String]) async {
        guard await account.prove(String(localized: "Delete codes forever")) else { return }
        await tryChange { try $0.deleteForever(ids: ids) }
    }

    /// "Import 21 codes" and "Restore".
    func bringIn(_ found: OtpImport, picks: [UInt32], keepGroups: Bool) async throws -> OtpImportReport {
        let (report, source) = try await change { vault -> (OtpImportReport, OtpSource) in
            (try vault.import(import: found, picks: picks, keepGroups: keepGroups), found.source())
        }
        // An export of another app says nothing about the codes in the old file.
        if source == .beebeebBackup { box.dropOld() }
        return report
    }

    // MARK: what is only shown to the owner

    func showSetupKey(_ id: String) async {
        if await account.prove(String(localized: "Show the setup key")) { open(.setupKey(id)) }
    }

    /// Every "Make a backup file" and "Back up" of the app.
    func makeBackup() async {
        if await account.prove(String(localized: "Make a backup file")) { open(.makeBackup) }
    }

    func reloadWidgets() { WidgetCenter.shared.reloadAllTimelines() }
}
