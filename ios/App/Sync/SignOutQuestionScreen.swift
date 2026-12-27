import SwiftUI

/// Keep the codes on this phone, after signing out. Nothing is removed until it is answered.
struct SignOutQuestionScreen: View {
    @Environment(AppModel.self) private var app
    @State private var asksOwnCode = false
    @State private var busy = false
    /// Read once: the answer clears it while this screen is still closing.
    @State private var leaving = Leaving.last

    var body: some View {
        NavigationStack {
            QuestionPage(icon: "iphone", title: "Keep your codes on this phone?", text: text) {
                MainButton("Keep them", id: "leaving-keep") { answer(keep: true) }
                TextButton("Remove them from this phone", red: true, id: "leaving-remove") { remove() }
            }
            .toolbar {
                // Closing is keeping.
                ToolbarItem(placement: .topBarLeading) {
                    Button { answer(keep: true) } label: { Image(systemName: "xmark") }
                        .accessibilityLabel(Text("Close")).accessibilityIdentifier("leaving-close")
                }
            }
        }
        .disabled(busy)
        .ownCodeQuestion($asksOwnCode,
                         onBackup: { Task { await app.makeBackup() } },
                         onKeep: { answer(keep: true) },
                         onRemove: { answer(keep: false) })
        .accessibilityIdentifier("leaving")
    }

    /// A code from a link can have been added since: the account doesn't have that one either.
    private var waiting: Int { max(leaving?.waiting ?? 0, Int(app.syncState.waiting)) }

    /// Sync has gone off by now. Core forgets the time of the last sync then, when the codes were being taken off the account and no answer came.
    private var isOnlyHere: Bool {
        (leaving?.onlyHere ?? true) || (app.syncState.userId != nil && app.syncState.lastSyncedMs == nil)
    }

    private var text: String? {
        guard let leaving else { return nil }
        if leaving.copyThere == true {
            switch waiting {
            case 0: return String(localized: "Sync was off. Your account has your codes as they were at the last sync.")
            case 1: return String(localized: "Sync was off. 1 change is only on this phone.")
            default: return String(localized: "Sync was off. \(waiting) changes are only on this phone.")
            }
        }
        if isOnlyHere { return String(localized: "Your codes are only on this phone.") }
        switch waiting {
        case 0: return nil
        case 1: return String(localized: "1 change is not on your account yet.")
        default: return String(localized: "\(waiting) changes are not on your account yet.")
        }
    }

    private func answer(keep: Bool) {
        guard !busy else { return }
        busy = true
        Task {
            await app.answerLeaving(keep: keep)
            busy = false
        }
    }

    private func remove() {
        guard !busy else { return }
        busy = true
        Task {
            defer { busy = false }
            // What waits is only here, and without a last sync nobody knows what the account still has: then this proves and counts first.
            // What another device deleted from the account stays in the Trash here, and core doesn't count that as waiting.
            if isOnlyHere || leaving?.checked != true || waiting > 0 || !app.snapshot.trash.isEmpty {
                guard await app.account.prove(String(localized: "Delete codes forever")) else { return }
                guard await app.askDeleteAll() else { return }
            }
            // A backup file that was made since then takes the danger away.
            if leaving?.ownCode ?? true, app.risk != .none {
                asksOwnCode = true
            } else {
                await app.answerLeaving(keep: false)
            }
        }
    }
}
