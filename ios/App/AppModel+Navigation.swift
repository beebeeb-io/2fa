import SwiftUI
import UIKit

extension AppModel {
    // MARK: opening something over the tabs

    /// One thing at a time: what is open closes first, then the new one opens.
    func open(_ new: AppSheet) {
        if cover != nil || choosesPicture { afterClosing = { [weak self] in self?.sheet = new }; closeAll() } else { sheet = new }
    }

    func open(_ new: AppCover) {
        if sheet != nil || choosesPicture { afterClosing = { [weak self] in self?.cover = new }; closeAll() } else { cover = new }
    }

    /// The shared sign-in. `forCodes`: somebody who asks for the codes of the other phone is not asked again whether to sync.
    func signIn(forCodes: Bool = false) {
        signInIsForCodes = forCodes
        open(.signIn)
    }

    /// The system's picture picker (`PictureFlow` shows it and reads the picture).
    func openPictures() {
        if sheet != nil || cover != nil { afterClosing = { [weak self] in self?.choosesPicture = true }; closeAll() } else { choosesPicture = true }
    }

    private func closeAll() {
        sheet = nil
        cover = nil
        choosesPicture = false
    }

    /// Called when a sheet, a cover or the picture picker is gone. When another one took its place already, that one ends it.
    func closed() {
        guard sheet == nil, cover == nil, !choosesPicture else { return }
        isCovered = false
        // Whatever closed the account page: a code over it that is not saved yet goes on over the list.
        if let left = overAccount { overAccount = nil; sheet = left; return }
        if let next = afterClosing { afterClosing = nil; next(); return }
        // A link that had to wait comes before the questions.
        if waitingLink != nil { followLink() } else { askAboutEmptied() }
    }

    /// Whether something from outside may take the place of what is open. Asks when something there would be lost.
    func mayCloseSheet() async -> Bool {
        await settled()
        if UnsavedCode.isOpen {
            return await Ask.yes(String(localized: "This code isn't saved"),
                                 String(localized: "If the service already uses it, you need it to sign in."),
                                 button: String(localized: "Don't save"), red: true)
        }
        switch sheet {
        case .edit, .importing, .makeBackup:
            return await Ask.yes(String(localized: "Close what is open now?"),
                                 String(localized: "Anything you haven't saved there is lost."),
                                 button: String(localized: "Close"), red: true)
        default:
            return true
        }
    }

    /// Waits until a question is answered and what slides away is gone: what opens before that can get lost.
    private func settled() async {
        var tries = 0
        while Ask.isOpen || isCovered && sheet == nil && cover == nil && tries < 20 {
            if !Ask.isOpen { tries += 1 }
            try? await Task.sleep(for: .milliseconds(50))
        }
    }

    // MARK: the account over the tabs

    /// The sign-in or an account page fills the screen. Nothing from outside closes it.
    var accountIsOpen: Bool {
        switch cover {
        case .signIn, .account: true
        default: false
        }
    }

    /// The sign-in or the account page goes away, also by itself, for instance because the session ended. A code over it that is not saved
    /// yet goes on over the list.
    func closeAccount() {
        if let left = overAccount {
            let next = afterClosing
            overAccount = nil
            afterClosing = { [weak self] in
                self?.afterClosing = next
                self?.sheet = left
            }
        }
        // A link came while a page of the account was open and nobody is signed in: it needs the sign-in.
        if case .account? = cover, account.person == nil, account.hasPendingPage, overAccount == nil, afterClosing == nil {
            cover = .signIn
            return
        }
        cover = nil
        // Or "App lock" later jumps to the page of that old link and closes.
        if account.person == nil { account.dropPendingLink() }
    }

    /// Closes the screen of a new code, wherever it stands.
    func closeNewCode() {
        if overAccount != nil { overAccount = nil } else { sheet = nil }
    }

    /// An import or the scanner does not fit over an account page: it opens when that closes.
    func openWhenAccountCloses(_ next: @escaping () -> Void) {
        if accountIsOpen { afterClosing = next } else { next() }
    }

    // MARK: questions

    /// Somebody emptied the account elsewhere: that must be answered, but never throws away what somebody is typing.
    func askAboutEmptied() {
        // A link comes first, one that waits and one that is being followed. This is asked again after it.
        guard waitingLink == nil, linkCameAt.map({ Date().timeIntervalSince($0) > 5 }) ?? true else { return }
        if askAboutLeaving() { return }
        // While this phone empties the account itself there is nothing to ask.
        guard stage == .ready, !runner.isHeld, syncState.outcome == .emptiedElsewhere,
              sheet == nil, cover == nil, !choosesPicture, !isCovered, !account.isLocked else { return }
        cover = .emptiedElsewhere
    }

    func openCode(_ id: String) {
        sheet = nil
        cover = nil
        tab = .codes
        codesPath = [.detail(id)]
    }

    // MARK: the scanner and links

    /// What a scan, a picture or a link gave. False when it was nothing for us and the scanner should go on looking.
    @discardableResult
    func take(_ result: OtpScanResult, from origin: NewCode.Origin) -> Bool {
        switch result {
        case .code(let code):
            let check = AppSheet.check(NewCode(code: code, origin: origin))
            // The account page may be waiting for the six digits of this very code.
            if accountIsOpen { overAccount = check } else { open(check) }
            return true
        case .import(let found):
            openWhenAccountCloses { [weak self] in self?.open(.importing(.ready(found))) }
            return true
        case .notACode(let reason):
            if origin == .link { Ask.tell(Words.text(for: reason)) }
            return false
        case .part:
            // One part of an export arrived as a link: the scanner collects the rest.
            if origin == .link { openWhenAccountCloses { [weak self] in self?.open(.scan(.googleExport)) } }
            return false
        case .seen:
            return false
        }
    }

    func openLink(_ url: URL) {
        let before = waitingLink
        waitingLink = url
        followLink()
        if waitingLink == nil {
            // One that waited longer goes on waiting.
            waitingLink = before
        } else if isFirstStart, welcomeWasShown, Self.addsCodes(url) {
            say(String(localized: "Another app wants to add this code."))
        }
    }

    private static func addsCodes(_ url: URL) -> Bool {
        ["otpauth", "otpauth-migration"].contains(url.scheme?.lowercased() ?? "")
    }

    /// Links wait until the vault is open and the app is unlocked, and one for the account until it is known who is signed in.
    func followLink() {
        guard let url = waitingLink, stage == .ready, !account.isLocked else { return }
        if let id = WidgetReveal.id(in: url) {
            // The app asks who is there, and the system only shows that once the app is in front.
            guard isInFront else { return }
            waitingLink = nil
            Task { await showInWidget(id) }
        } else if Self.addsCodes(url) {
            if isFirstStart {
                // Somebody may be creating an account there: the link waits for `firstStartIsDone`.
                if welcomeWasShown { return }
                skipsWelcome = true
            }
            waitingLink = nil
            let text = url.absoluteString
            bring { await self.takeLink(text) }
        } else if account.isKnown {
            waitingLink = nil
            if account.open(url), account.hasPendingPage { showAccountLink() }
        }
    }

    /// The account page finds the link by itself, and so do the shared sign-in and the first start. What is on the screen already takes it
    /// too: closing that could throw away what somebody is doing there.
    private func showAccountLink() {
        if isFirstStart || accountIsOpen { return }
        bring {
            // When the person keeps what is open, the page of the account shows the link the next time it opens.
            guard await self.mayCloseSheet(), self.account.hasPendingPage, !self.accountIsOpen else { return }
            if self.account.person == nil { self.signIn() } else { self.open(.account(.home)) }
        }
    }

    /// It takes a moment before the page of a link is there. A question about sync in that moment would stand in its place, so those come after.
    private func bring(_ work: @escaping @MainActor () async -> Void) {
        linkCameAt = Date()
        Task {
            await work()
            await settled()
            linkCameAt = nil
            // For a link that opened nothing. Otherwise `closed()` asks.
            if afterClosing == nil { askAboutEmptied() }
        }
    }

    /// The shared sign-in is over. A link that had to wait for it, such as the one that signs in another device, is next.
    func signInIsDone() {
        // Nobody has to be welcomed any more, also when a link had skipped the welcome.
        if account.person != nil { settings.firstStartDone = true }
        if overAccount == nil, account.person != nil, account.hasPendingPage { open(.account(.home)) } else { closeAccount() }
    }

    /// After "Show code" on the widget.
    private func showInWidget(_ id: String) async {
        guard let item = item(id), case .totp = item.options.kind else { return }
        // The lock screen that was just answered is the same question.
        let justUnlocked = unlockedAt.map { Date().timeIntervalSince($0) < 10 } ?? false
        if !justUnlocked {
            guard await account.prove(String(localized: "Show the code on the widget")) else { return }
        }
        WidgetReveal.show(id, until: Date().addingTimeInterval(WidgetReveal.seconds))
        reloadWidgets()
        // Never over something somebody is typing.
        if sheet == nil, cover == nil { openCode(id) }
        say(String(localized: "The code is on your widget."))
    }

    // MARK: front and back

    func cameToFront() {
        isInFront = true
        clock.setInFront(true)
        runner.setInFront(true)
        passRunner.setInFront(true)
        // One from the widget waited for this.
        followLink()
        Task {
            if stage == .ready {
                // iOS keeps the app alive for days: what is in the Trash for longer than 30 days goes now too.
                _ = try? await box.run { try $0.cleanTrash() }
                await reload()
                await tidyPass()
                // AutoFill may have been turned on in Settings meanwhile.
                await CodeIdentities.write(snapshot.items)
            } else if stage == .cantOpen(.notNow) {
                await start()
            }
        }
    }

    func wentToBack() {
        isInFront = false
        clock.setInFront(false)
        runner.setInFront(false)
        passRunner.setInFront(false)
        shownUntil = [:]
        if case .setupKey = sheet { sheet = nil }
    }

    func unlocked() {
        unlockedAt = Date()
        // Behind the lock nobody gets the key, so the run of coming to the front did nothing.
        runner.now()
        passRunner.now()
        followLink()
        askAboutEmptied()
    }

    // MARK: the banner above the list

    enum CodesBanner: Equatable {
        case emptiedElsewhere, newMasterKey, signInAgain, ownCode, limitReached, noBackup
    }

    /// One at a time: the first that holds, in the order of the cases. What is wrong with the account itself (`GateAccountBanner`) stands
    /// above it and never takes its place: a frozen account can last, and a backup matters most then.
    var banner: CodesBanner? {
        guard stage == .ready else { return nil }
        if syncState.outcome == .emptiedElsewhere { return .emptiedElsewhere }
        // Before the one about the own code: that one can stay for weeks and would hide that nothing syncs. And before a new master key:
        // nothing can be done about that while signed out, and signing in may bring the right key.
        if syncState.on, account.isKnown, account.person == nil || syncState.outcome == .signedOut { return .signInAgain }
        if syncState.on, syncState.outcome == .keyChanged, !newMasterKeyLater { return .newMasterKey }
        if case .noOtherCopy = risk { return .ownCode }
        if syncState.on, syncState.outcome == .limitReached { return .limitReached }
        return needsBackup ? .noBackup : nil
    }

    private var needsBackup: Bool {
        let count = snapshot.items.count
        guard count > 0, backup.lastSavedMs == nil, !accountHasCopy else { return false }
        guard let closed = settings.backupBannerClosedAt else { return true }
        return Date().timeIntervalSince(closed) > 7 * 24 * 3600 || count >= settings.backupBannerCodes + 5
    }

    /// Everything here is on the account too, where a new phone can read it.
    private var accountHasCopy: Bool {
        guard syncState.on, syncState.lastSyncedMs != nil else { return false }
        switch syncState.outcome {
        case .readOnly: return syncState.waiting == 0
        case .notEnabled, .keyChanged, .emptiedElsewhere: return false
        default: return true
        }
    }

    func closeBackupBanner() {
        settings.backupBannerClosedAt = Date()
        settings.backupBannerCodes = snapshot.items.count
    }
}

private extension Ask {
    /// A question or a message stands on the screen, one of ours or one of a screen.
    static var isOpen: Bool {
        let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
        for window in windows where !window.isHidden && window.windowLevel == .normal {
            var top = window.rootViewController
            while let next = top?.presentedViewController {
                if next is UIAlertController { return true }
                top = next
            }
        }
        return false
    }
}
