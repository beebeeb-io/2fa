import SwiftUI
import UniformTypeIdentifiers

/// The pages after the first one. Each step carries what its page shows: a page that is pushed can be drawn before a value that was set beside it
/// has arrived, and then it stays empty.
enum ImportStep: Hashable {
    case howTo(OtpSource)
    case password(Held<ImportFile>)
    case overview(Held<OtpImport>)
    /// What core left out, and the new codes the person left unchecked.
    case skipped([OtpSkipped], [OtpImportRow])
    case done(Held<ImportResult>)
    case failed(Held<Error>)

    /// About one file. These pages go when another file is chosen.
    var isAboutFile: Bool {
        switch self {
        case .password, .failed: true
        default: false
        }
    }
}

/// Lets a step carry any value: every one that is made counts as a new one.
struct Held<Value>: Hashable {
    private let id = UUID()
    let value: Value

    init(_ value: Value) { self.value = value }

    static func == (one: Self, other: Self) -> Bool { one.id == other.id }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

/// What came of an import, for the last page.
struct ImportResult {
    let report: OtpImportReport
    let source: OtpSource
    let skipped: [OtpSkipped]
    /// New codes that were left unchecked.
    let left: [OtpImportRow]
}

/// The whole import in one sheet, with its own NavigationStack.
struct ImportFlow: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss
    let start: ImportStart

    @State private var path: [ImportStep] = []
    @State private var source: OtpSource?
    @State private var choosesFile = false
    @State private var reading: Task<Void, Never>?
    /// Counts the files that were tried: one that was stopped must not clear the task of the next.
    @State private var attempt = 0
    @State private var pickerOpenedItself = false

    var body: some View {
        NavigationStack(path: $path) {
            first
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button { dismiss() } label: { Image(systemName: "xmark") }
                            .accessibilityLabel(Text("Close")).accessibilityIdentifier("import-close")
                    }
                }
                .navigationDestination(for: ImportStep.self) { page($0) }
        }
        .disabled(reading != nil)
        .overlay { if reading != nil { opening } }
        .interactiveDismissDisabled(reading != nil)
        // Every kind of file: an export can have any name, core looks at what is in it.
        .fileImporter(isPresented: $choosesFile, allowedContentTypes: [.data]) { picked in
            switch picked {
            case .success(let url): read(url)
            case .failure(let error): if (error as? CocoaError)?.code != .userCancelled { fail(error) }
            }
        }
        .task {
            guard case .restore = start, !pickerOpenedItself else { return }
            pickerOpenedItself = true
            // The sheet has to stand before something can open over it.
            try? await Task.sleep(for: .milliseconds(600))
            if !Task.isCancelled { choosesFile = true }
        }
        .onDisappear { reading?.cancel() }
    }

    // MARK: the pages

    @ViewBuilder private var first: some View {
        switch start {
        case .choose:
            ImportFromScreen { picked in
                source = picked
                if picked == .beebeebBackup { choosesFile = true } else { path.append(.howTo(picked)) }
            }
        case .restore:
            RestoreStartScreen { choosesFile = true }
        case .ready(let found):
            ImportOverviewScreen(found: found, restoring: false, onDone: finish)
        }
    }

    @ViewBuilder private func page(_ step: ImportStep) -> some View {
        switch step {
        case .howTo(let source):
            ImportHowToScreen(source: source) { choosesFile = true }
        case .password(let file):
            ImportPasswordScreen(source: passwordSource(of: file.value), fileName: file.value.name, bytes: file.value.bytes, onOpen: show, onFail: fail) {
                path.removeAll(where: \.isAboutFile)
                choosesFile = true
            }
        case .overview(let found):
            ImportOverviewScreen(found: found.value, restoring: isRestore, onDone: finish)
        case .skipped(let skipped, let left):
            ImportSkippedScreen(skipped: skipped, left: left)
        case .done(let result):
            ImportDoneScreen(result: result.value, onShow: showCodes)
        case .failed(let error):
            ImportFailedScreen(error: error.value, restoring: isRestore) {
                path.removeAll(where: \.isAboutFile)
                choosesFile = true
            }
        }
    }

    private var opening: some View {
        VStack(spacing: Space.sm) {
            HStack(spacing: Space.md) {
                ProgressView()
                Text("Opening the file…").font(.body).foregroundStyle(t.text)
            }
            .accessibilityElement(children: .combine).accessibilityIdentifier("import-opening")
            // A file in the cloud can take long to come in.
            Button { stopReading() } label: {
                Text("Cancel").font(.body.weight(.medium)).foregroundStyle(t.textSecondary)
                    .frame(minWidth: 120, minHeight: 44).contentShape(Rectangle())
            }
            .buttonStyle(PressStyle()).accessibilityIdentifier("import-stop")
        }
        .padding([.horizontal, .top], Space.lg).padding(.bottom, Space.sm)
        .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
        .shadow(color: .black.opacity(0.15), radius: 8, y: 2)
    }

    private var isRestore: Bool {
        if case .restore = start { true } else { source == .beebeebBackup }
    }

    /// Nil for one of our own backups, also when it was chosen under the name of another app.
    private func passwordSource(of file: ImportFile) -> OtpSource? {
        isRestore || file.name.lowercased().hasSuffix(".bb2fa") ? nil : source
    }

    // MARK: the work

    private func read(_ url: URL) {
        stopReading()
        let mine = attempt
        reading = Task {
            defer { if mine == attempt { reading = nil } }
            do {
                let new = try await ImportFile.read(url)
                guard !Task.isCancelled else { return }
                do {
                    let opened = try await VaultBox.away { try otpReadFile(fileName: new.name, bytes: new.bytes, password: nil) }
                    guard !Task.isCancelled else { return }
                    await show(opened)
                } catch OtpError.NeedsPassword {
                    if !Task.isCancelled { path.append(.password(Held(new))) }
                }
            } catch {
                if !Task.isCancelled { fail(error) }
            }
        }
    }

    private func stopReading() {
        reading?.cancel()
        reading = nil
        attempt += 1
    }

    private func fail(_ error: Error) {
        path.append(.failed(Held(error)))
    }

    /// The file is open: on to the overview.
    private func show(_ opened: OtpImport) async {
        guard await makeRoom(), !Task.isCancelled else { return }
        path.append(.overview(Held(opened)))
    }

    /// On a phone whose codes can't be opened, a new vault is only made now: the backup file did open, so there is something to put in it.
    private func makeRoom() async -> Bool {
        guard app.stage != .ready else { return true }
        do {
            _ = try await app.box.run { $0.backupState().codes }
        } catch OtpError.WrongVaultKey, OtpError.Damaged {
            return await app.startEmpty(keepingOld: true)
        } catch {
            app.sayFailed(Words.text(for: error))
            return false
        }
        await app.start()
        return app.stage == .ready
    }

    private func finish(_ new: ImportResult) {
        app.settings.firstStartDone = true
        path = [.done(Held(new))]
    }

    private func showCodes() {
        app.tab = .codes
        app.codesPath = []
        app.group = nil
        dismiss()
    }
}

/// Behind the system's file picker when somebody restores a backup, and what is left when that is cancelled.
private struct RestoreStartScreen: View {
    @Environment(\.theme) private var t
    let onFile: () -> Void

    var body: some View {
        ScrollView {
            EmptyScreen(icon: "clock.arrow.circlepath", title: "Restore a backup file", text: "Made with Beebeeb 2FA") {
                MainButton("Choose the file", id: "restore-choose", action: onFile)
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(t.bg)
        .navigationTitle(Text("Restore")).navigationBarTitleDisplayMode(.inline)
        .accessibilityElement(children: .contain).accessibilityIdentifier("restore-start")
    }
}
