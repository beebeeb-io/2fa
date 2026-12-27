import AuthenticationServices
import SwiftUI

/// Our list in the system's sheet, and the code iOS offers above the keyboard.
final class CredentialProviderViewController: ASCredentialProviderViewController {
    private var isOnScreen = false
    private var whenOnScreen: (() -> Void)?

    // MARK: what iOS asks

    override func prepareOneTimeCodeCredentialList(for serviceIdentifiers: [ASCredentialServiceIdentifier]) {
        let site = AskingSite(serviceIdentifiers)
        embed(FillScreen(
            list: FillList(site: site),
            onPick: { [weak self] item in await self?.pick(item, at: site) ?? true },
            onCancel: { [weak self] in self?.cancel(.userCanceled) }))
    }

    /// A code that was picked above the keyboard. With App lock on it needs our own question first.
    override func provideCredentialWithoutUserInteraction(for credentialRequest: any ASCredentialRequest) {
        guard let id = Self.codeId(in: credentialRequest) else { return cancel(.credentialIdentityNotFound) }
        guard !LockGate.isOn else { return cancel(.userInteractionRequired) }
        Task { await fillPicked(id) }
    }

    override func prepareInterfaceToProvideCredential(for credentialRequest: any ASCredentialRequest) {
        guard let id = Self.codeId(in: credentialRequest) else { return cancel(.credentialIdentityNotFound) }
        embed(FillCover())
        // The question can't be shown before this view is in a window.
        startOnScreen { [weak self] in
            Task {
                guard let self else { return }
                if await LockGate.mayFill(over: self) { await self.fillPicked(id) } else { self.cancel(.userCanceled) }
            }
        }
    }

    private static func codeId(in request: any ASCredentialRequest) -> String? {
        guard let request = request as? ASOneTimeCodeCredentialRequest else { return nil }
        return request.credentialIdentity.recordIdentifier
    }

    // MARK: filling

    /// From the list. False when it failed; saying no to the lock is not a failure, the list stays open.
    private func pick(_ item: OtpItem, at site: AskingSite) async -> Bool {
        guard await LockGate.mayFill(over: self) else { return true }
        if let host = site.host { await remember(item, at: host) }
        guard let code = try? await Self.makeCode(item.id) else { return false }
        finish(code)
        return true
    }

    private func fillPicked(_ id: String) async {
        do {
            if let code = try await Self.makeCode(id) { finish(code) } else { cancel(.credentialIdentityNotFound) }
        } catch OtpError.NotFound {
            cancel(.credentialIdentityNotFound)
        } catch {
            cancel(.failed)
        }
    }

    /// The code of this moment. For a counter code the next one, and the new counter is saved first.
    private static func makeCode(_ id: String) async throws -> String? {
        try await Awake.run {
            try await VaultBox.shared.runIfMade { vault in
                guard let item = vault.snapshot().items.first(where: { $0.id == id }) else { throw OtpError.NotFound }
                guard item.isTimeBased else { return try vault.nextCounterCode(id: id).code }
                return try vault.codeAt(id: id, nowMs: CodeClock.ms(Date())).code
            }
        }
    }

    /// Next time this code is the first suggestion here, and iOS offers it above the keyboard, also when another code of this
    /// site was offered before. Failing is no reason not to fill.
    private func remember(_ item: OtpItem, at host: String) async {
        let id = item.id, isNew = !item.sites.contains(host)
        let items = try? await Awake.run {
            try await VaultBox.shared.runIfMade { vault in
                if isNew { try vault.rememberSite(id: id, site: host) }
                return vault.snapshot().items
            }
        }
        guard let items else { return }
        CodeIdentities.filled(id)
        // Goes on after the sheet has closed.
        Task { try? await Awake.run { await CodeIdentities.write(items) } }
    }

    private func finish(_ code: String) {
        extensionContext.completeOneTimeCodeRequest(using: ASOneTimeCodeCredential(code: code), completionHandler: nil)
    }

    private func cancel(_ reason: ASExtensionError.Code) {
        extensionContext.cancelRequest(withError: NSError(domain: ASExtensionErrorDomain, code: reason.rawValue))
    }

    // MARK: the view

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        isOnScreen = true
        runWaiting()
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        isOnScreen = false
    }

    private func startOnScreen(_ work: @escaping () -> Void) {
        whenOnScreen = work
        if isOnScreen { runWaiting() }
    }

    private func runWaiting() {
        let work = whenOnScreen
        whenOnScreen = nil
        work?()
    }

    private func embed(_ screen: some View) {
        for old in children {
            old.willMove(toParent: nil)
            old.view.removeFromSuperview()
            old.removeFromParent()
        }
        let host = UIHostingController(rootView: Themed { screen })
        addChild(host)
        host.view.frame = view.bounds
        host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        host.view.backgroundColor = .systemGroupedBackground
        view.addSubview(host.view)
        host.didMove(toParent: self)
    }
}
