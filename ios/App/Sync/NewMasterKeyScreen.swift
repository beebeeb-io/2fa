import SwiftUI

/// The codes on the account were locked with another key than the one of this phone.
struct NewMasterKeyScreen: View {
    @Environment(AppModel.self) private var app
    @State private var busy = false

    var body: some View {
        QuestionPage(icon: "key", title: "The codes on your account can't be opened here",
                     text: String(localized: "This phone has another key than the one they were locked with. Codes on your other phone keep working: make a backup file there first.")) {
            MainButton("Not now", id: "key-not-now") {
                app.newMasterKeyLater = true
                close()
            }
            if app.snapshot.items.isEmpty {
                SecondButton("Restore a backup file", id: "key-restore") { app.open(.importing(.restore)) }
            } else {
                TextButton("Replace them with the codes on this phone", red: true, id: "key-replace") { replace() }
            }
        }
        .disabled(busy)
        .interactiveDismissDisabled(busy)
        .onChange(of: isOver) { _, over in if over, !busy { close() } }
        .accessibilityIdentifier("key-changed")
    }

    /// The codes on the account can be opened again, or this is not the moment to replace them.
    private var isOver: Bool {
        if !app.syncState.on || (app.account.isKnown && app.account.person == nil) { return true }
        switch app.syncState.outcome {
        case .upToDate, .limitReached, .readOnly, .signedOut, .emptiedElsewhere, .notEnabled: return true
        case .keyChanged, .trouble, nil: return false
        }
    }

    /// Only this screen: a link can have put another one in its place.
    private func close() { if case .newMasterKey = app.sheet { app.sheet = nil } }

    private func replace() {
        guard !busy else { return }
        busy = true
        Task {
            defer { busy = false }
            // It stays while it asks, also when a run ends meanwhile, so what is true is looked at again after each answer.
            let isSure = await Ask.yes(String(localized: "Replace them with the codes on this phone?"),
                                       String(localized: "Codes that are not on this phone are lost for good."),
                                       button: String(localized: "Replace"), red: true)
            if isSure, !isOver, await app.removeFromAccount(sendAgain: true) {
                close()
            } else if isOver {
                close()
            }
        }
    }
}
