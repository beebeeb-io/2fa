import SwiftUI

extension AppModel {
    /// After every sign-in, also the one of the first start. Somebody who signs in to get the codes on the other phone gets them;
    /// everybody else is asked. Codes that belong to another account stay here, and sync waits for the switch: who came for it lands there.
    func signedIn(_ session: AccountGate.Session) async {
        Leaving.last = nil
        let userId = session.userId
        let isForCodes = signInIsForCodes
        signInIsForCodes = false
        // An app that was closed halfway after signing in does this at its next start, while the vault is still being read.
        while stage == .opening, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(50)) }
        // A vault that can't be opened has its own screen, and that one goes on from here. Cancelled: the session ended already, so
        // nothing may start for this account any more.
        guard stage == .ready, !Task.isCancelled else { return }
        if let before = syncState.userId, before != userId {
            let wasOn = syncState.on
            if wasOn { _ = try? await change { try $0.syncOff() } }
            if isForCodes, snapshot.items.isEmpty, snapshot.trash.isEmpty {
                // Nothing here belongs to the other account.
                await turnSyncOn(userId)
            } else if isForCodes || wasOn {
                // The switch there asks before these codes go to this account too.
                tab = .settings
                settingsPath = [.sync]
            }
        } else if !syncState.on {
            if isForCodes {
                await turnSyncOn(userId)
            } else {
                runner.asksToSync = true
            }
        }
        await reload()
        // The question comes when the sign-in has closed: `closed()` or `firstStartIsDone()` asks it.
        runner.now()
        passFollows()
    }

    /// Every way out of the first screens.
    func firstStartIsDone() {
        settings.firstStartDone = true
        // Without an account nobody waits for the link that wanted one.
        if account.person == nil { account.dropPendingLink() }
        // A link that waited while somebody signed in or made an account comes first. When it closes, the questions follow.
        if account.person != nil, account.hasPendingPage {
            open(.account(.home))
        } else if waitingLink != nil {
            followLink()
        } else {
            askAboutEmptied()
        }
    }

    /// The account and the vault are both read. An app that was installed again can still be signed in: there is nothing to welcome then,
    /// only the question about the codes.
    func becameKnown() {
        passFollows()
        // The link that started the app may have waited for this.
        followLink()
        guard !settings.firstStartDone, account.person != nil else {
            // The app may have been closed before "Keep your codes on this phone?" was answered.
            askAboutEmptied()
            return
        }
        runner.asksToSync = !syncState.on
        // The code of a link is on the screen, or about to be. The question follows when that closes.
        if skipsWelcome { settings.firstStartDone = true } else { firstStartIsDone() }
    }

    /// "Sync your codes with this account?", once after signing in. True when it is asked.
    private func askToSync() -> Bool {
        guard runner.asksToSync, settings.firstStartDone, stage == .ready, sheet == nil, cover == nil, !choosesPicture, !isCovered,
              !account.isLocked, let person = account.person else { return false }
        runner.asksToSync = false
        guard !syncState.on else { return false }
        Task {
            let isEmpty = snapshot.items.isEmpty && snapshot.trash.isEmpty
            if await Ask.yes(String(localized: "Sync your codes with this account?"),
                             isEmpty
                                 ? String(localized: "Codes that are on your account come to this phone. New ones are encrypted here before they leave it.")
                                 : String(localized: "They are encrypted on this phone before they leave it."),
                             button: String(localized: "Sync"), cancel: String(localized: "Not now")) {
                await turnSyncOn(person.userId)
            }
        }
        return true
    }

    /// Signed in, signed out, or another name on the account.
    func personChanged() async {
        guard account.isKnown else { return }
        if account.person == nil { runner.asksToSync = false }
        if account.person != nil || !account.leftByChoice { Leaving.last = nil }
        passFollows()
        // Only after signing out here. A session that ended otherwise leaves sync on: the banner then says that it is paused.
        if account.leftByChoice, syncState.on { await turnSyncOff() }
        await reload()
        if account.person != nil { runner.now() }
        guard account.leftByChoice, Leaving.last != nil else { return }
        // The question comes over the list. The account page closes first, also when it is sliding away already, and `closed()` then asks.
        // A sheet stays open until the person closes it: signing out takes a while, and a new code can be in there by now.
        if sheet == nil, cover == nil, !choosesPicture {
            askAboutEmptied()
        } else if sheet == nil, cover != .leaving {
            choosesPicture = false
            // Keeps a code that is not saved yet.
            closeAccount()
        }
    }

    /// The switch on the Sync screen, turned on.
    @discardableResult
    func turnSyncOn(_ userId: String? = nil) async -> Bool {
        guard let userId = userId ?? account.person?.userId else { return false }
        guard await tryChange({ try $0.syncOn(userId: userId) }) else { return false }
        runner.now()
        return true
    }

    /// After its question.
    func turnSyncOff() async { await tryChange { try $0.syncOff() } }

    /// Empties the account after the account's own proof. `sendAgain` sends the codes of this phone right after it. False when the
    /// person cancelled or when it did not work; a message says so. When the answer got lost, the next run finds out.
    func removeFromAccount(sendAgain: Bool) async -> Bool {
        guard account.person != nil else {
            sayFailed(String(localized: "Sync is paused: sign in again."))
            return false
        }
        let reason = sendAgain ? String(localized: "Replace the codes on my account") : String(localized: "Remove codes from my account")
        let token: String
        do {
            guard let given = try await account.confirmToken(reason) else { return false }
            token = given
        } catch is AccountGate.OtherAccount {
            sayFailed(String(localized: "Sync is paused: sign in again."))
            return false
        } catch {
            sayFailed(String(localized: "Couldn't reach the server. Check your connection."))
            return false
        }
        let end = await runner.alone { await empty(token, sendAgain: sendAgain) }
        askAboutEmptied()
        switch end {
        case .done: return true
        case .signedOut: sayFailed(String(localized: "Sync is paused: sign in again."))
        case .notReached: sayFailed(String(localized: "Couldn't reach the server. Check your connection."))
        case .failed(let text): sayFailed(text)
        }
        return false
    }

    private enum Emptying { case done, signedOut, notReached, failed(String) }

    /// The request, and three times more at most when this phone first has to read what another one changed. The proof still counts then.
    private func empty(_ token: String, sendAgain: Bool) async -> Emptying {
        for round in 0...3 {
            // A run before this found the account empty, so nothing is left to replace. A removal is sent all the same: another phone can
            // have filled the account since.
            if round == 0, sendAgain, !syncState.on { return .done }
            if round == 0, sendAgain {
                // The codes there are only given up while they can't be opened here.
                switch syncState.outcome {
                case .keyChanged: break
                case .signedOut: return .signedOut
                case .trouble, nil: return .failed(Words.tryAgain)
                default: return .done
                }
            }
            if round > 0 {
                switch await runner.once() {
                case .nothing: return .failed(Words.tryAgain)
                case .notReached, .done(.trouble(code: "offline")): return .notReached
                case .done(.signedOut): return .signedOut
                case .done(let outcome):
                    // An earlier request had worked after all, and only its answer was lost.
                    if !syncState.on { return .done }
                    if sendAgain, outcome != .keyChanged {
                        if case .trouble = outcome { return .failed(Words.tryAgain) }
                        return .done
                    }
                }
            }
            guard let session = await account.session(), session.userId == syncState.userId else { return .signedOut }
            do {
                let request = try await box.run { try $0.removeFromAccountRequest(confirmToken: token, sendAgain: sendAgain) }
                let answer: AuthHttpResponse
                do {
                    answer = try await account.send(request, for: session.userId)
                } catch is AccountGate.OtherAccount {
                    return .signedOut
                } catch {
                    return .notReached
                }
                if answer.status == 401 {
                    account.refused(answer)
                    return .signedOut
                }
                if answer.status == 403, answer.bodyJson.contains("account_frozen") {
                    return .failed(String(localized: "Your account is frozen. Your codes work as always, but changes don't sync until it is opened again."))
                }
                try await change { try $0.removedFromAccount(masterKey: session.masterKey, response: answer, sendAgain: sendAgain) }
                return .done
            } catch OtpError.SyncFirst {
                continue
            } catch {
                return .failed(Words.text(for: error))
            }
        }
        return .failed(Words.tryAgain)
    }

    /// The answer when the account was emptied elsewhere. True keeps the codes and turns sync off.
    func answerEmptied(keep: Bool) async {
        guard await tryChange({ try $0.keepAfterEmptied(keep: keep) }) else { return }
        if !keep { forgetTraces() }
        // A link can have put something else there meanwhile.
        if cover == .emptiedElsewhere { cover = nil }
    }

    /// Before the shared sign-out finishes, while the session still works. It has a few seconds and asks nothing.
    func signingOut() async -> Bool {
        guard stage == .ready else { return true }
        let checked = syncState.on ? await runner.lastTry() : false
        await reload()
        // The server may have ended the session just now; then this is no longer the person's own choice.
        guard let person = account.person, !(snapshot.items.isEmpty && snapshot.trash.isEmpty) else { return true }
        Leaving.last = Leaving(syncState, risk: risk, person: person.userId, checked: checked)
        return true
    }

    /// "Keep your codes on this phone?", after signing out, and the question after signing in. True when one is asked or still has to be.
    func askAboutLeaving() -> Bool {
        guard account.leftByChoice, Leaving.last != nil else { return askToSync() }
        if stage == .ready, sheet == nil, cover == nil, !choosesPicture, !isCovered, !account.isLocked { cover = .leaving }
        return true
    }

    /// The answer to it.
    func answerLeaving(keep: Bool) async {
        if keep {
            if syncState.on { guard await tryChange({ try $0.syncOff() }) else { return } }
        } else {
            guard await tryChange({ try $0.eraseAll() }) else { return }
            // An old file that could not be opened goes too.
            box.dropOld()
            forgetTraces()
        }
        Leaving.last = nil
        if cover == .leaving { cover = nil }
    }

    /// What this phone remembers about codes that are gone.
    private func forgetTraces() {
        settings.forgetCopied()
        CodeIdentities.forgetFilled()
        WidgetReveal.hide()
        reloadWidgets()
    }
}
