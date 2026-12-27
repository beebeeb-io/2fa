import os
import SwiftUI

/// The password of a file.
struct ImportPasswordScreen: View {
    /// Nil when the file is one of our own backups.
    let source: OtpSource?
    let fileName: String
    let bytes: Data
    let onOpen: (OtpImport) async -> Void
    /// Something another password won't solve. Without it the reason stands under the field.
    var onFail: ((Error) -> Void)? = nil
    /// Another file is the only way on.
    var onFile: (() -> Void)? = nil

    @State private var password = ""
    @State private var error: String?
    @State private var lacksMemory = false
    @State private var opening: Task<Void, Never>?
    @FocusState private var typing: Bool

    var body: some View {
        PageScroll {
            LabelledField("Password", error: error, hint: (source ?? .beebeebBackup).passwordHint, focused: typing) {
                PasswordField(text: $password, id: "import-password", focus: $typing, place: true, onSubmit: open)
            }
            .disabled(opening != nil)
            if lacksMemory {
                Note("This phone has too little memory to open this file. Export again in Ente Auth as plain text.", tone: .red,
                     icon: "exclamationmark.triangle")
            }
            if lacksMemory, let onFile {
                MainButton("Choose the file", id: "import-choose-again", action: onFile)
            } else {
                MainButton(opening == nil ? "Open" : "Opening the file…", busy: opening != nil, id: "import-open", action: open)
                    .disabled(password.isEmpty)
            }
        } bottom: {
            EmptyView()
        }
        .navigationTitle(source.map { Text(verbatim: $0.title) } ?? Text("Restore")).navigationBarTitleDisplayMode(.inline)
        .interactiveDismissDisabled(opening != nil)
        .accessibilityElement(children: .contain).accessibilityIdentifier("import-password-screen")
        .task {
            // While the page is still sliding in, iOS drops the request for the keyboard.
            try? await Task.sleep(for: .milliseconds(350))
            if !Task.isCancelled, opening == nil, !lacksMemory { typing = true }
        }
        .onChange(of: password) { error = nil; lacksMemory = false }
        // Going back means: don't go on with this file.
        .onDisappear { opening?.cancel(); password = "" }
    }

    private func open() {
        guard opening == nil, !password.isEmpty else { return }
        error = nil
        let (name, content, typed) = (fileName, bytes, password)
        // Core asks for up to 1 GiB for an encrypted Ente Auth export. iOS doesn't refuse that, it ends the app.
        let needsMuch = content.range(of: Data("kdfParams".utf8)) != nil
        opening = Task {
            defer { opening = nil }
            do {
                let found = try await VaultBox.away { () throws -> OtpImport in
                    // Zero means that iOS doesn't say.
                    let free = os_proc_available_memory()
                    if needsMuch, free > 0, free < 1_200_000_000 { throw OtpError.Internal(detail: "memory") }
                    return try otpReadFile(fileName: name, bytes: content, password: typed)
                }
                if !Task.isCancelled { await onOpen(found) }
            } catch {
                if !Task.isCancelled { failed(error) }
            }
        }
    }

    private func failed(_ error: Error) {
        switch error {
        case OtpError.WrongPassword, OtpError.NeedsPassword:
            tell(String(localized: "That password doesn't open this file."))
            typing = true
        case OtpError.Internal(let detail) where source != nil && detail.contains("memory"):
            typing = false
            lacksMemory = true
            AccessibilityNotification.Announcement(
                String(localized: "This phone has too little memory to open this file. Export again in Ente Auth as plain text.")).post()
        case OtpError.Internal:
            tell(Words.tryAgain)
        default:
            if let onFail { onFail(error) } else { tell(Words.text(for: error)) }
        }
    }

    /// The field says it aloud as well.
    private func tell(_ text: String) { error = text }
}
