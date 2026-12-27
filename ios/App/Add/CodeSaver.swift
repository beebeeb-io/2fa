import Observation
import SwiftUI

/// Saving a new code, the same for a scanned one and a typed one.
@MainActor @Observable
final class CodeSaver {
    private(set) var saving = false
    /// Why it was not saved. The screen stays open.
    private(set) var error: String?

    /// A code that is here already, or in the Trash.
    struct Known {
        let id: String
        let name: String
        let inTrash: Bool
        let code: OtpNewCode
        let details: OtpDetails
    }
    fileprivate var known: Known?
    fileprivate var asksKnown = false

    func save(_ code: OtpNewCode, _ details: OtpDetails, evenIfKnown: Bool = false, in app: AppModel) {
        run {
            do {
                let id = try await app.change { try $0.add(code: code, details: details, evenIfKnown: evenIfKnown) }
                app.added(id)
            } catch OtpError.AlreadyHere(let id) {
                if app.item(id) == nil { await app.reload() }
                let trashed = app.snapshot.trash.first { $0.id == id }
                let item = trashed ?? app.item(id)
                let names = item.map { [$0.service, $0.account] } ?? [details.service, details.account]
                self.known = Known(id: id, name: names.filter { !$0.isEmpty }.joined(separator: ", "),
                                   inTrash: trashed != nil, code: code, details: details)
                self.asksKnown = true
            }
        }
    }

    fileprivate func putBack(_ id: String, in app: AppModel) {
        run {
            try await app.change { try $0.restore(ids: [id]) }
            app.added(id)
        }
    }

    private func run(_ work: @escaping @MainActor () async throws -> Void) {
        guard !saving else { return }
        saving = true
        error = nil
        Task {
            do { try await work() } catch { fail(Self.text(for: error)) }
            saving = false
        }
    }

    private func fail(_ text: String) {
        error = text
        AccessibilityNotification.Announcement(text).post()
    }

    private static func text(for error: Error) -> String {
        switch error {
        case OtpError.Storage: String(localized: "Not saved. This phone may be full.")
        case OtpError.TooMany: String(localized: "Not saved. 5,000 codes is the most.")
        default: Words.text(for: error)
        }
    }
}

private struct KnownCodeDialog: ViewModifier {
    @Environment(AppModel.self) private var app
    @Bindable var saver: CodeSaver

    func body(content: Content) -> some View {
        content.alert(saver.known?.inTrash == true ? Text("This code is in the Trash") : Text("You already have this code"),
                      isPresented: $saver.asksKnown, presenting: saver.known) { known in
            if known.inTrash {
                Button("Put it back") { saver.putBack(known.id, in: app) }.accessibilityIdentifier("known-restore")
            } else if app.overAccount != nil {
                // The account page under it asks for the six digits.
                Button("Copy code") {
                    app.closeNewCode()
                    if let item = app.item(known.id) { app.copy(item) }
                }
                .accessibilityIdentifier("known-copy")
            } else {
                Button("Open it") { app.openCode(known.id) }.accessibilityIdentifier("known-open")
            }
            Button("Add anyway") { saver.save(known.code, known.details, evenIfKnown: true, in: app) }.accessibilityIdentifier("known-add")
            Button("Cancel", role: .cancel) {}.accessibilityIdentifier("known-cancel")
        } message: { known in
            Text(verbatim: known.name)
        }
    }
}

extension View {
    /// The question when the code is here already.
    func knownCodeDialog(_ saver: CodeSaver) -> some View { modifier(KnownCodeDialog(saver: saver)) }

    /// The question before a code that is not saved is thrown away.
    func unsavedCodeDialog(isPresented: Binding<Bool>, onSave: @escaping () -> Void, onDrop: @escaping () -> Void) -> some View {
        alert("This code isn't saved", isPresented: isPresented) {
            Button("Don't save", role: .destructive, action: onDrop).accessibilityIdentifier("unsaved-drop")
            Button("Save code", action: onSave).keyboardShortcut(.defaultAction).accessibilityIdentifier("unsaved-save")
        } message: {
            Text("If the service already uses it, you need it to sign in.")
        }
    }
}
