import SwiftUI

/// Password, save, done; opened by `AppModel.makeBackup` only.
struct MakeBackupScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss

    private enum Field { case password, again }
    /// Core's answer, and the password it is about.
    private struct Checked: Equatable {
        let password: String
        let answer: OtpPasswordCheck
    }

    @State private var password = ""
    @State private var again = ""
    @State private var checked: Checked?
    @State private var busy = false
    @State private var document: BackupDocument?
    @State private var saves = false
    @State private var saved = false
    @State private var error: String?
    @FocusState private var field: Field?

    private var isStrongEnough: Bool { checked?.password == password && checked?.answer.ok == true }
    private var isReady: Bool { isStrongEnough && password == again }
    /// Not while the second one is still being typed.
    private var differs: Bool { !again.isEmpty && !password.hasPrefix(again) }
    private var hasBeebeebCode: Bool { app.snapshot.items.contains { $0.isBeebeebAccount } }

    var body: some View {
        NavigationStack {
            if saved { done } else { form }
        }
        .interactiveDismissDisabled(busy)
        .fileExporter(isPresented: $saves, document: document, contentType: .twoFactorBackup,
                      defaultFilename: BackupDocument.name()) { answer in
            switch answer {
            case .success: Task { await finish() }
            case .failure(let error): notSaved(error)
            }
        }
    }

    // MARK: the password

    private var form: some View {
        PageScroll {
            VStack(alignment: .leading, spacing: Space.lg) {
                VStack(alignment: .leading, spacing: Space.sm) {
                    LabelledField("Password", focused: field == .password) {
                        PasswordField(text: $password, new: true, id: "backup-password", focus: $field, place: .password) { field = .again }
                    }
                    if let checked {
                        StrengthLine(strength: password.isEmpty ? nil : Int(checked.answer.strength))
                        Text(advice(checked.answer)).font(.footnote).foregroundStyle(t.textSecondary)
                            .accessibilityIdentifier("backup-minimum")
                    }
                }
                LabelledField("Confirm password", error: differs ? String(localized: "The two passwords differ.") : nil,
                              focused: field == .again) {
                    SecureField("Type it again", text: $again)
                        .textContentType(.newPassword).textInputAutocapitalization(.never).autocorrectionDisabled()
                        .submitLabel(.go).onSubmit(make)
                        .focused($field, equals: .again).accessibilityIdentifier("backup-password-again")
                }
            }
            .disabled(busy)
            Text("We can't reset this password. Without it the file can't be opened.").font(.footnote).foregroundStyle(t.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            if let error {
                Note("\(error)", tone: .red, icon: "exclamationmark.triangle").accessibilityIdentifier("backup-error")
            }
            if hasBeebeebCode { driveNote }
        } bottom: {
            MainButton(busy ? "Locking your codes…" : "Make the file", busy: busy, id: "backup-run", action: make)
                .disabled(!isReady)
        }
        .navigationTitle(Text("Backup password")).navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !busy {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Image(systemName: "xmark") }
                        .accessibilityLabel(Text("Close")).accessibilityIdentifier("backup-close")
                }
            }
        }
        .accessibilityElement(children: .contain).accessibilityIdentifier("backup-password-screen")
        .onAppear { field = .password }
        .task(id: password) {
            let password = password
            // Waits for a pause in the typing.
            if checked != nil { try? await Task.sleep(for: .milliseconds(120)) }
            guard !Task.isCancelled,
                  let answer = try? await VaultBox.away({ otpCheckBackupPassword(password: password) }),
                  !Task.isCancelled else { return }
            checked = Checked(password: password, answer: answer)
        }
    }

    private func advice(_ answer: OtpPasswordCheck) -> LocalizedStringResource {
        let least = Int(answer.minLength)
        // Long enough and still refused: easy to guess.
        return password.count >= least && !answer.ok && checked?.password == password
            ? "Choose a longer password." : "At least \(least) characters"
    }

    private var driveNote: some View {
        Note("Don't keep this file in Beebeeb Drive only. To get in there you need the code that is in it.", tone: .orange,
             icon: "exclamationmark.triangle")
    }

    // MARK: the file

    private func make() {
        guard isReady, !busy else { return }
        busy = true
        error = nil
        field = nil
        let password = password
        Task {
            defer { busy = false }
            do {
                document = BackupDocument(bytes: try await app.box.runSlow { try $0.makeBackup(password: password) })
                saves = true
            } catch {
                tell(Words.text(for: error))
            }
        }
    }

    /// Only a file that is really there counts as a backup.
    private func finish() async {
        await app.tryChange { try $0.backupSaved() }
        document = nil
        password = ""
        again = ""
        saved = true
    }

    private func notSaved(_ error: Error) {
        document = nil
        if (error as? CocoaError)?.code == .userCancelled { return }
        tell(String(localized: "The file wasn't saved. Try again, or choose another place."))
    }

    private func tell(_ text: String) {
        error = text
        AccessibilityNotification.Announcement(text).post()
    }

    // MARK: saved

    private var done: some View {
        DoneScreen(title: String(localized: "Backup file saved")) {
            Text("Remember its password. You need both on a new phone.").font(.body).foregroundStyle(t.textSecondary)
                .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
        } actions: {
            if hasBeebeebCode { driveNote }
            MainButton("Done", id: "backup-done") { dismiss() }
        }
        .accessibilityElement(children: .contain).accessibilityIdentifier("backup-saved")
    }
}

/// Four bars; VoiceOver gets a word.
private struct StrengthLine: View {
    @Environment(\.theme) private var t
    /// 0 to 4, from core. Nil while nothing is typed.
    let strength: Int?

    var body: some View {
        let lit = strength.map { min(4, max(1, $0)) } ?? 0
        HStack(spacing: Space.xs) {
            ForEach(1...4, id: \.self) { bar in
                Capsule().fill(bar <= lit ? t.text : t.selection).frame(height: 3)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(word(lit)))
        .accessibilityHidden(lit == 0)
        .accessibilityIdentifier("backup-strength")
    }

    private func word(_ lit: Int) -> LocalizedStringResource {
        switch lit {
        case 0, 1: "Weak password"
        case 2: "Fair password"
        case 3: "Good password"
        default: "Strong password"
        }
    }
}
