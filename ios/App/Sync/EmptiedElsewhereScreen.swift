import SwiftUI

/// The account was emptied on another device. It has to be answered, so there is no way around it.
struct EmptiedElsewhereScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @State private var asksOwnCode = false
    @State private var busy = false

    var body: some View {
        QuestionPage(icon: "icloud.slash", orange: true, title: "Your codes were removed from your account",
                     text: String(localized: "Someone who is signed in to your account did this on another device. They are still on this phone.")) {
            // This screen comes back when the account page or the sign-in closes.
            Button { openPassword() } label: {
                (Text("Wasn't it you?") + Text(verbatim: " ") + Text("Change your password.").fontWeight(.semibold).underline().foregroundStyle(t.text))
                    .font(.footnote).foregroundStyle(t.textSecondary).multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity, minHeight: 44).contentShape(Rectangle())
            }
            .buttonStyle(PressStyle()).accessibilityIdentifier("emptied-password")
            MainButton("Keep them on this phone", id: "emptied-keep") { answer(keep: true) }
            TextButton("Remove them here too", red: true, id: "emptied-remove") { remove() }
        }
        .disabled(busy)
        .onChange(of: canClose, initial: true) { _, can in if can, app.cover == .emptiedElsewhere { app.cover = nil } }
        .ownCodeQuestion($asksOwnCode,
                         onBackup: { Task { await app.makeBackup() } },
                         onKeep: { answer(keep: true) },
                         onRemove: { proveAndRemove() })
        .accessibilityIdentifier("emptied")
    }

    /// Another phone filled the account again, or sync went off: nothing is asked any more. A run that didn't get through says nothing
    /// about that.
    private var isOver: Bool {
        guard app.syncState.on else { return true }
        switch app.syncState.outcome {
        case .upToDate, .limitReached, .readOnly, .keyChanged: return true
        default: return false
        }
    }

    /// The screen stays while a question or a proof is open over it.
    private var canClose: Bool { isOver && !busy && !asksOwnCode }

    /// Without a session there is no page to change the password on. Signing in comes first, and then this screen again.
    private func openPassword() {
        guard app.account.isKnown else { return }
        if app.account.person == nil { app.signIn() } else { app.open(.account(.password)) }
    }

    private func answer(keep: Bool) { work { await give(keep: keep) } }

    /// One question: the one about the own code of the person counts more than the other.
    private func remove() {
        guard app.risk == .none else { asksOwnCode = true; return }
        work {
            guard await Ask.yes(String(localized: "Remove your codes from this phone?"),
                                String(localized: "Without a backup file you can't get them back."),
                                button: String(localized: "Remove"), red: true) else { return }
            await prove()
        }
    }

    private func proveAndRemove() { work { await prove() } }

    private func prove() async {
        guard !isOver, await app.account.prove(String(localized: "Delete codes forever")) else { return }
        await give(keep: false)
    }

    private func give(keep: Bool) async {
        // What was asked can be over since.
        guard !isOver else { return }
        await app.answerEmptied(keep: keep)
    }

    private func work(_ job: @escaping @MainActor () async -> Void) {
        guard !busy else { return }
        busy = true
        Task {
            await job()
            busy = false
        }
    }
}
