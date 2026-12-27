import SwiftUI

/// Check a new code and save it.
struct CheckCodeScreen: View {
    let new: NewCode

    private enum Field { case service, account }

    @Environment(AppModel.self) private var app
    @Environment(CodeClock.self) private var clock
    @Environment(\.theme) private var t
    @FocusState private var field: Field?

    @State private var saver = CodeSaver()
    @State private var service = ""
    @State private var account = ""
    @State private var groupId: String?
    /// Nil until core told what is in the code.
    @State private var options: OtpOptions?
    @State private var live: LiveCode?
    @State private var making = false
    @State private var newGroup: GroupNameTask?
    @State private var asksLeave = false
    @State private var screenId = UUID()

    var body: some View {
        NavigationStack {
            PageScroll {
                if new.origin == .link { Note("Another app wants to add this code.") }
                NewTile(service: service, account: account, size: 72).frame(maxWidth: .infinity)
                names
                if let options { code(options) }
            } bottom: {
                ErrorLine(text: saver.error)
                MainButton("Save code", busy: saver.saving, id: "check-save", action: save).disabled(options == nil || !hasName)
            }
            .navigationTitle("Check and save").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { asksLeave = true } label: { Image(systemName: "xmark") }
                        .disabled(saver.saving)
                        .accessibilityLabel(Text("Close")).accessibilityIdentifier("check-close")
                }
            }
        }
        .interactiveDismissDisabled()
        .watchesCodes()
        .task { await load() }
        .onChange(of: clock.now) { _, _ in makeCode() }
        .onAppear { UnsavedCode.set(true, by: screenId) }
        .onDisappear { UnsavedCode.set(false, by: screenId) }
        .knownCodeDialog(saver)
        .unsavedCodeDialog(isPresented: $asksLeave, onSave: save, onDrop: { app.closeNewCode() })
        .groupNameDialog($newGroup) { groupId = $0 }
    }

    private var hasName: Bool { !service.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    // MARK: the fields

    private var names: some View {
        VStack(spacing: 0) {
            row("Service") {
                TextField("", text: $service, axis: .vertical).textInputAutocapitalization(.words)
                    .focused($field, equals: .service)
                    .accessibilityLabel(Text("Service")).accessibilityIdentifier("check-service")
            }
            Divider().padding(.leading, Space.lg)
            row("Account") {
                TextField("", text: $account, axis: .vertical).textInputAutocapitalization(.never).keyboardType(.emailAddress)
                    .focused($field, equals: .account)
                    .accessibilityLabel(Text("Account")).accessibilityIdentifier("check-account")
            }
            Divider().padding(.leading, Space.lg)
            row("Group") { groupMenu }
        }
        .autocorrectionDisabled()
        .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
        .stops($service, at: TextLimit.name)
        .stops($account, at: TextLimit.name)
        .onChange(of: service) { _, text in if let line = oneLine(text) { service = line; field = nil } }
        .onChange(of: account) { _, text in if let line = oneLine(text) { account = line; field = nil } }
    }

    private func row(_ label: LocalizedStringResource, @ViewBuilder value: () -> some View) -> some View {
        let field = value()
        return AdaptiveStack(alignment: .firstTextBaseline, spacing: Space.md) {
            Text(label).foregroundStyle(t.text).accessibilityHidden(true)
            AlignedValue { field }
        }
        .font(.body)
        .padding(.horizontal, Space.lg).padding(.vertical, Space.md).frame(minHeight: 50)
    }

    private var groupMenu: some View {
        let name = app.groupName(groupId) ?? String(localized: "None")
        return Menu {
            Picker("Group", selection: $groupId) {
                Text("None").tag(String?.none)
                ForEach(app.snapshot.groups, id: \.id) { group in Text(verbatim: group.name).tag(String?.some(group.id)) }
            }
            .pickerStyle(.inline)
            Button { newGroup = .new } label: { Label("New group", systemImage: "plus") }.accessibilityIdentifier("check-new-group")
        } label: {
            HStack(spacing: Space.sm) {
                Text(verbatim: name).multilineTextAlignment(.trailing)
                Image(systemName: "chevron.up.chevron.down").font(.footnote).foregroundStyle(t.textTertiary).accessibilityHidden(true)
            }
            .foregroundStyle(t.textSecondary).contentShape(Rectangle())
        }
        .accessibilityLabel(Text("Group")).accessibilityValue(Text(verbatim: name)).accessibilityIdentifier("check-group")
    }

    /// Return in a field that wraps gives a line break; here it only closes the keyboard.
    private func oneLine(_ text: String) -> String? {
        text.contains(where: \.isNewline) ? text.split(whereSeparator: \.isNewline).joined(separator: " ") : nil
    }

    // MARK: the code

    @ViewBuilder private func code(_ options: OtpOptions) -> some View {
        if case .hotp = options.kind {
            Text("Save it first, then tap it in the list for the first code.").font(.subheadline).foregroundStyle(t.textSecondary)
        } else {
            let face = CodeFace.timed(live, digits: options.digits, clock: clock)
            VStack(alignment: .leading, spacing: Space.sm) {
                Card {
                    AdaptiveStack(spacing: Space.md) {
                        CodeDigits(face, size: 56).frame(maxWidth: .infinity, alignment: .leading)
                        if let seconds = face.seconds {
                            HStack(spacing: 10) {
                                Text(verbatim: "\(seconds)").font(.body.weight(.medium)).monospacedDigit()
                                    .foregroundStyle(face.last ? t.redText : t.textSecondary)
                                TimeRing(seconds: seconds, fraction: face.fraction, last: face.last, size: 32, showsSeconds: false)
                            }
                            .fixedSize()
                        }
                    }
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text("Code"))
                // Read when VoiceOver arrives here, and not again every second.
                .accessibilityValue(Text(verbatim: spoken(face)))
                .accessibilityIdentifier("check-code")
                Text("Save this code first. Then enter it at the service.").font(.subheadline).foregroundStyle(t.textSecondary)
                    .padding(.horizontal, Space.xs)
            }
        }
    }

    private func spoken(_ face: CodeFace) -> String {
        var parts = [live.map { CodeSpeech.digits($0.digits) } ?? ""]
        if let seconds = face.seconds { parts.append(String(localized: "\(seconds) seconds left")) }
        return parts.filter { !$0.isEmpty }.joined(separator: ", ")
    }

    private func load() async {
        guard options == nil else { return }
        let code = new.code
        guard let (details, found) = try? await VaultBox.away({ (code.details(), code.options()) }) else { return }
        service = details.service
        account = details.account
        groupId = app.group
        options = found
        makeCode()
        if !hasName { field = .service }
    }

    private func makeCode() {
        guard !making, let options, case .totp = options.kind else { return }
        let now = clock.nowMs
        if let live, live.code.validFromMs <= now, live.code.validUntilMs > now { return }
        making = true
        let code = new.code
        Task {
            if let fresh = try? await VaultBox.away({ LiveCode(code.preview(nowMs: CodeClock.ms(Date()))) }) { live = fresh }
            making = false
        }
    }

    private func save() {
        guard options != nil, hasName else { field = .service; return }
        field = nil
        saver.save(new.code, OtpDetails(service: service, account: account, note: "", groupId: groupId, favorite: false), in: app)
    }
}

/// At the end of the row, and under the label at the largest text sizes.
private struct AlignedValue<Content: View>: View {
    @Environment(\.dynamicTypeSize) private var size
    @ViewBuilder var content: () -> Content
    var body: some View {
        content()
            .multilineTextAlignment(size.isAccessibilitySize ? .leading : .trailing)
            .frame(maxWidth: .infinity, alignment: size.isAccessibilitySize ? .leading : .trailing)
    }
}
