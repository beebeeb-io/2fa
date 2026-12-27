import SwiftUI

/// A setup key by hand.
struct EnterKeyScreen: View {
    private enum Field { case service, account, key, number }
    private enum Kind { case time, counter }

    /// What core has to look at.
    private struct Input: Equatable {
        var key: String
        var options: OtpOptions?
    }

    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.accessibilityReduceMotion) private var still
    @FocusState private var field: Field?

    @State private var saver = CodeSaver()
    @State private var service = ""
    @State private var account = ""
    @State private var key = ""
    @State private var advanced = false
    @State private var kind = Kind.time
    @State private var algorithm = OtpAlgorithm.sha1
    @State private var digits: UInt8 = 6
    @State private var period = "30"
    /// A counter starts at 1 unless the service says otherwise.
    @State private var counter = "1"

    // The last answer of core and the input it belongs to; the code only counts for that input. The error stays until the next answer.
    @State private var checked: Input?
    @State private var code: OtpNewCode?
    @State private var keyError: String?

    @State private var asksLeave = false
    @State private var screenId = UUID()

    var body: some View {
        NavigationStack {
            ScrollViewReader { page in
                ScrollView {
                    VStack(alignment: .leading, spacing: Space.lg) {
                        if let error = saver.error {
                            Note("\(error)", tone: .red, icon: "exclamationmark.triangle")
                                .id("key-error").accessibilityIdentifier("key-error")
                        }
                        fields
                        advancedPart
                    }
                    .padding(Space.lg)
                }
                // Save is in the bar, so the page can be scrolled down when it fails.
                .onChange(of: saver.error) { _, new in
                    if new != nil { withAnimation(still ? nil : .default) { page.scrollTo("key-error", anchor: .top) } }
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .background(t.bg)
            .navigationTitle("Enter a setup key").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(action: close) { Image(systemName: "xmark") }
                        .disabled(saver.saving)
                        .accessibilityLabel(Text("Close")).accessibilityIdentifier("key-close")
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: save) { Text("Save").fontWeight(.semibold).foregroundStyle(canSave ? t.accentTextOn : t.textTertiary) }
                        .buttonStyle(.borderedProminent).tint(t.accent)
                        .disabled(!canSave || saver.saving)
                        .accessibilityIdentifier("key-save")
                }
            }
        }
        .interactiveDismissDisabled(valid != nil || saver.saving)
        .task(id: input) { await check(input) }
        .onAppear { field = .service }
        .stops($service, at: TextLimit.name)
        .stops($account, at: TextLimit.name)
        .onChange(of: valid != nil) { _, on in UnsavedCode.set(on, by: screenId) }
        .onDisappear {
            UnsavedCode.set(false, by: screenId)
            key = ""
            checked = nil
            code = nil
        }
        .knownCodeDialog(saver)
        .unsavedCodeDialog(isPresented: $asksLeave, onSave: save, onDrop: { app.sheet = nil })
    }

    // MARK: what is filled in

    private var isLink: Bool { key.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().hasPrefix("otpauth://") }
    private var hasName: Bool { !service.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private var input: Input { Input(key: key, options: options) }
    /// The code of what is in the fields right now.
    private var valid: OtpNewCode? { checked == input ? code : nil }
    private var canSave: Bool { valid != nil && hasName }

    /// Nil when the period or the counter is not a number we can use.
    private var options: OtpOptions? {
        switch kind {
        case .time:
            guard let seconds = UInt32(period), (1...86_400).contains(seconds) else { return nil }
            return OtpOptions(kind: .totp(periodSecs: seconds), algorithm: algorithm, digits: digits)
        case .counter:
            guard let start = UInt64(counter) else { return nil }
            return OtpOptions(kind: .hotp(counter: start), algorithm: algorithm, digits: digits)
        }
    }

    /// What is wrong with the period or the counter. A link brings its own.
    private var numberError: String? {
        guard options == nil, !isLink else { return nil }
        return kind == .time ? String(localized: "Fill in a number from 1 to 86400.") : String(localized: "Fill in a whole number.")
    }

    // MARK: the fields

    @ViewBuilder private var fields: some View {
        LabelledField("Service", focused: field == .service) {
            TextField("", text: $service).textInputAutocapitalization(.words).autocorrectionDisabled()
                .focused($field, equals: .service).submitLabel(.next).onSubmit { field = .account }
                .accessibilityIdentifier("key-service")
        }
        LabelledField("Account", focused: field == .account) {
            TextField("", text: $account).textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.emailAddress)
                .focused($field, equals: .account).submitLabel(.next).onSubmit { field = .key }
                .accessibilityIdentifier("key-account")
        }
        LabelledField("Setup key", error: keyError, focused: field == .key) {
            TextField("", text: $key, axis: .vertical)
                .font(.system(.body, design: .monospaced))
                .textInputAutocapitalization(.characters).autocorrectionDisabled().keyboardType(.asciiCapable)
                .focused($field, equals: .key).submitLabel(.done)
                .privacySensitive()
                .accessibilityIdentifier("key-key")
        }
        .onChange(of: key) { _, text in tidy(text) }
    }

    /// Capitals, and no line breaks: Return only closes the keyboard. A pasted link stays as it is.
    private func tidy(_ text: String) {
        var new = text
        if new.contains(where: \.isNewline) {
            new.removeAll(where: \.isNewline)
            if text.last?.isNewline == true { field = nil }
        }
        if !isLink { new = new.uppercased() }
        if new != text { key = new }
    }

    private var advancedPart: some View {
        VStack(alignment: .leading, spacing: Space.sm) {
            VStack(spacing: 0) {
                Button { withAnimation(still ? nil : .snappy) { advanced.toggle() } } label: {
                    HStack {
                        Text("Advanced").font(.body).foregroundStyle(t.text)
                        Spacer()
                        Image(systemName: "chevron.down").font(.subheadline.weight(.semibold)).foregroundStyle(t.textSecondary)
                            .rotationEffect(.degrees(advanced ? 180 : 0)).accessibilityHidden(true)
                    }
                    .padding(.horizontal, Space.lg).padding(.vertical, Space.md).frame(minHeight: 50).contentShape(Rectangle())
                }
                .buttonStyle(PressStyle())
                .accessibilityValue(advanced ? Text("Open") : Text("Closed"))
                .accessibilityIdentifier("key-advanced")
                if advanced {
                    // A link says these things itself.
                    advancedRows.disabled(isLink).opacity(isLink ? 0.5 : 1)
                }
            }
            .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
            // Also while the card is closed: Save stays off because of it.
            ErrorLine(text: numberError)
            if advanced {
                Text("Leave this as it is unless the service says otherwise.").font(.footnote).foregroundStyle(t.textSecondary)
                    .fixedSize(horizontal: false, vertical: true).padding(.horizontal, Space.lg)
            }
        }
        .onChange(of: numberError) { _, new in if let new { AccessibilityNotification.Announcement(new).post() } }
    }

    private var advancedRows: some View {
        VStack(spacing: 0) {
            Divider().padding(.leading, Space.lg)
            Choice(label: "Kind", value: kind == .time ? String(localized: "Time-based") : String(localized: "Counter-based"),
                   id: "key-kind", selection: $kind) {
                Text("Time-based").tag(Kind.time)
                Text("Counter-based").tag(Kind.counter)
            }
            Divider().padding(.leading, Space.lg)
            Choice(label: "Algorithm", value: algorithmName, id: "key-algorithm", selection: $algorithm) {
                Text(verbatim: "SHA-1").tag(OtpAlgorithm.sha1)
                Text(verbatim: "SHA-256").tag(OtpAlgorithm.sha256)
                Text(verbatim: "SHA-512").tag(OtpAlgorithm.sha512)
            }
            Divider().padding(.leading, Space.lg)
            Choice(label: "Digits", value: "\(digits)", id: "key-digits", selection: $digits) {
                ForEach([UInt8(6), 7, 8], id: \.self) { Text(verbatim: "\($0)").tag($0) }
            }
            Divider().padding(.leading, Space.lg)
            switch kind {
            case .time: number("Period in seconds", text: $period, id: "key-period")
            case .counter: number("Counter", text: $counter, id: "key-counter")
            }
        }
    }

    private var algorithmName: String {
        switch algorithm {
        case .sha1: "SHA-1"
        case .sha256: "SHA-256"
        case .sha512: "SHA-512"
        }
    }

    private func number(_ label: LocalizedStringResource, text: Binding<String>, id: String) -> some View {
        AdvancedRow(label: label) {
            TextField("", text: text).keyboardType(.numberPad).foregroundStyle(t.text)
                .focused($field, equals: .number)
                .accessibilityLabel(Text(label)).accessibilityHint(Text(verbatim: numberError ?? "")).accessibilityIdentifier(id)
        }
    }

    // MARK: work

    private func check(_ input: Input) async {
        let text = input.key
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return answer(input, nil, nil) }
        // A link brings its own options, so wrong numbers under Advanced do not matter then.
        guard let options = input.options ?? (isLink ? OtpOptions(kind: .totp(periodSecs: 30), algorithm: .sha1, digits: 6) : nil) else {
            return answer(input, nil, nil)
        }
        do {
            let (found, details, own) = try await VaultBox.away {
                let found = try OtpNewCode.fromKey(key: text, options: options)
                return (found, found.details(), found.options())
            }
            guard !Task.isCancelled, input == self.input else { return }
            answer(input, found, nil)
            if isLink { fillIn(details, own) }
        } catch {
            guard !Task.isCancelled, input == self.input else { return }
            answer(input, nil, tooShort(text) ? nil : errorText(error))
        }
    }

    private func answer(_ input: Input, _ found: OtpNewCode?, _ error: String?) {
        checked = input
        code = found
        keyError = error
    }

    /// One letter is no key yet, and neither is the start of a link; that is no mistake.
    private func tooShort(_ text: String) -> Bool {
        text.count < 2 || "otpauth://".hasPrefix(text.lowercased())
    }

    private func errorText(_ error: Error) -> String {
        if case OtpError.BadLink = error { return Words.text(for: OtpError.BadKey) }
        return Words.text(for: error)
    }

    /// A whole link in the key field: shows what it says, and never replaces a name that was typed.
    private func fillIn(_ details: OtpDetails, _ own: OtpOptions) {
        if !hasName { service = details.service }
        if account.isEmpty { account = details.account }
        algorithm = own.algorithm
        digits = own.digits
        switch own.kind {
        case .totp(let seconds): kind = .time; period = String(seconds)
        case .hotp(let start): kind = .counter; counter = String(start)
        }
    }

    private func close() {
        if valid != nil { asksLeave = true } else { app.sheet = nil }
    }

    private func save() {
        guard let code = valid else { return }
        guard hasName else { field = .service; return }
        field = nil
        saver.save(code, OtpDetails(service: service, account: account, note: "", groupId: nil, favorite: false), in: app)
    }
}

/// A row of the card with its value at the end, and under the label at the largest text sizes.
private struct AdvancedRow<Value: View>: View {
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var size
    let label: LocalizedStringResource
    @ViewBuilder var value: () -> Value

    var body: some View {
        let large = size.isAccessibilitySize
        AdaptiveStack(alignment: .firstTextBaseline, spacing: Space.md) {
            Text(label).foregroundStyle(t.text).accessibilityHidden(true)
            value()
                .multilineTextAlignment(large ? .leading : .trailing)
                .frame(maxWidth: .infinity, alignment: large ? .leading : .trailing)
        }
        .font(.body)
        .padding(.horizontal, Space.lg).padding(.vertical, Space.md).frame(minHeight: 50)
    }
}

/// A row that opens a menu with a few choices.
private struct Choice<Value: Hashable, Options: View>: View {
    @Environment(\.theme) private var t
    let label: LocalizedStringResource
    /// The words of what is chosen now.
    let value: String
    let id: String
    @Binding var selection: Value
    @ViewBuilder var options: () -> Options

    var body: some View {
        AdvancedRow(label: label) {
            Menu {
                Picker(selection: $selection, content: options) { Text(label) }.pickerStyle(.inline).labelsHidden()
            } label: {
                HStack(spacing: Space.sm) {
                    Text(verbatim: value)
                    Image(systemName: "chevron.up.chevron.down").font(.footnote).foregroundStyle(t.textTertiary).accessibilityHidden(true)
                }
                .foregroundStyle(t.textSecondary).contentShape(Rectangle())
            }
            .accessibilityLabel(Text(label)).accessibilityValue(Text(verbatim: value)).accessibilityIdentifier(id)
        }
    }
}
