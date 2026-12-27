import SwiftUI

/// One code.
struct DetailScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss
    let id: String

    var body: some View {
        List {
            if let item = app.item(id) {
                Section { DetailHead(item: item) }
                    .listRowBackground(Color.clear).listRowSeparator(.hidden)
                    .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 0, trailing: 0))
                Section { DetailCode(item: item) }
                    .listRowInsets(EdgeInsets(top: Space.lg, leading: Space.lg, bottom: Space.lg, trailing: Space.lg))
                if !item.earlier.isEmpty { EarlierTexts(item: item) }
                facts(item)
                actions
            }
        }
        .bbList(t)
        .listSectionSpacing(Space.lg)
        .contentMargins(.top, Space.xs, for: .scrollContent)
        .navigationTitle(Text(verbatim: ""))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button("Edit") { app.open(.edit(id)) }.accessibilityIdentifier("detail-edit")
            }
        }
        .watchesCodes()
        // A sync or another screen can take the code away while it is open.
        .task(id: app.item(id) == nil) { if app.item(id) == nil { dismiss() } }
        .accessibilityIdentifier("detail")
    }

    private func facts(_ item: OtpItem) -> some View {
        Section {
            Button { app.open(.moveToGroup([id])) } label: {
                ArrowRow { CardRow("Group", value: app.groupName(item.groupId) ?? String(localized: "None")) }
            }
            .accessibilityIdentifier("detail-group")
            Button { app.open(.edit(id)) } label: {
                ArrowRow { CardRow("Note", value: item.note.isEmpty ? nil : item.note).fitLines() }
            }
            .accessibilityHint(Text("Edit"))
            .accessibilityIdentifier("detail-note")
            Toggle(isOn: Binding(get: { app.item(id)?.favorite ?? false }, set: { on in Task { await app.setFavorite(item, on) } })) {
                Text("Favorite").font(.body).foregroundStyle(t.text)
            }
            .toggleStyle(.yellow)
            .accessibilityIdentifier("detail-favorite")
            CardRow("Kind", sub: kind(item.options)).accessibilityIdentifier("detail-kind")
            CardRow("Added", value: Words.day(item.createdAtMs)).accessibilityIdentifier("detail-added")
        }
    }

    private var actions: some View {
        Section {
            Button { Task { await app.showSetupKey(id) } } label: { ArrowRow { CardRow("Show setup key") } }
                .accessibilityIdentifier("detail-setup-key")
            Button(role: .destructive) { Task { await app.moveToTrash([id]) } } label: { CardRow("Move to Trash", red: true) }
                .accessibilityIdentifier("detail-trash")
        }
    }

    private func kind(_ options: OtpOptions) -> LocalizedStringResource {
        let algorithm = switch options.algorithm {
        case .sha1: "SHA-1"
        case .sha256: "SHA-256"
        case .sha512: "SHA-512"
        }
        let digits = Int(options.digits)
        switch options.kind {
        case .totp(let period): return "Time-based, \(Int(period)) seconds, \(algorithm), \(digits) digits"
        case .hotp: return "Counter-based, \(algorithm), \(digits) digits"
        }
    }
}

/// A row that opens something over this screen.
private struct ArrowRow<Content: View>: View {
    @Environment(\.theme) private var t
    @ViewBuilder var content: () -> Content
    var body: some View {
        HStack(spacing: Space.md) {
            content()
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary).accessibilityHidden(true)
        }
        .contentShape(Rectangle())
    }
}

private struct DetailHead: View {
    @Environment(\.theme) private var t
    let item: OtpItem

    var body: some View {
        AdaptiveStack(spacing: 14) {
            LetterTile(letter: item.letter, tone: item.tone, size: 56)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: item.service).font(.title2.weight(.bold)).foregroundStyle(t.text)
                if !item.account.isEmpty { Text(verbatim: item.account).font(.callout).foregroundStyle(t.textSecondary) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine).accessibilityAddTraits(.isHeader)
        .accessibilityIdentifier("detail-head")
    }
}

/// The code at its largest, the time it has left and the button that copies it.
private struct DetailCode: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    let item: OtpItem

    private var isCounter: Bool { if case .hotp = item.options.kind { true } else { false } }

    var body: some View {
        let face = app.face(item)
        VStack(alignment: .leading, spacing: Space.md) {
            HStack(spacing: Space.sm) {
                // The digits are a button as well, as they are on the list.
                Button { app.copy(item) } label: { code(face) }
                    .buttonStyle(PressStyle())
                    .accessibilityLabel(Text(verbatim: spoken(face)))
                    // VoiceOver reads the time when it arrives here and does not repeat it every second.
                    .accessibilityValue(face.seconds.map { Text("\($0) seconds left") } ?? Text(verbatim: ""))
                    .accessibilityHint(hint(face))
                    .accessibilityIdentifier("detail-code")
                if isCounter {
                    Button { Task { await app.makeCounterCode(item) } } label: {
                        Image(systemName: "arrow.clockwise").font(.title2.weight(.medium)).foregroundStyle(t.textSecondary)
                            .frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.borderless)
                    .accessibilityLabel(Text("New code"))
                    .accessibilityIdentifier("detail-refresh")
                }
            }
            MainButton("Copy code", id: "detail-copy") { app.copy(item) }
                .disabled(face.look == .notMade)
        }
    }

    private func code(_ face: CodeFace) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if face.look == .notMade {
                Text("Tap for a new code").font(.title3).foregroundStyle(t.textSecondary)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, minHeight: 64, alignment: .leading)
            } else {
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
                // Always there, so that the button does not move in the last seconds.
                under(face).font(.subheadline.monospacedDigit()).foregroundStyle(t.textSecondary)
            }
        }
        .contentShape(Rectangle())
    }

    private func under(_ face: CodeFace) -> Text {
        if let next = face.next { return Text("Next \(next)") }
        if let used = face.used { return Text("Used code \(String(used))") }
        return Text(verbatim: " ")
    }

    private func spoken(_ face: CodeFace) -> String {
        switch face.look {
        case .digits(let text): CodeSpeech.digits(text)
        case .hidden: String(localized: "Code hidden")
        case .notMade: String(localized: "Tap for a new code")
        }
    }

    private func hint(_ face: CodeFace) -> Text {
        switch face.look {
        case .digits: Text("Copies the code")
        case .hidden: Text("Shows and copies the code")
        case .notMade: Text("Makes and copies a new code")
        }
    }
}

/// Two phones changed the same text: the newest stands, the other one can be put back.
private struct EarlierTexts: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    let item: OtpItem

    var body: some View {
        Section {
            VStack(alignment: .leading, spacing: Space.md) {
                Text("Your other phone changed this at the same moment.").font(.callout.weight(.semibold)).foregroundStyle(t.text)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader).accessibilityIdentifier("detail-earlier")
                ForEach(Array(item.earlier.enumerated()), id: \.element) { index, earlier in
                    AdaptiveStack(spacing: Space.md) {
                        line(earlier).font(.subheadline).foregroundStyle(t.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Button { use(earlier) } label: {
                            Text("Use this").font(.subheadline.weight(.semibold)).foregroundStyle(t.text)
                                .padding(.horizontal, Space.lg).frame(minHeight: 38)
                                .background(t.selection, in: RoundedRectangle(cornerRadius: Radius.button))
                                .frame(minHeight: 44).contentShape(Rectangle())
                        }
                        .buttonStyle(PressStyle())
                        .accessibilityHint(line(earlier))
                        .accessibilityIdentifier("detail-earlier-use-\(index)")
                    }
                }
                TextButton("Keep the current text", id: "detail-earlier-keep") { keep() }.padding(.bottom, -Space.sm)
            }
            .padding(.vertical, Space.xs)
        }
    }

    private func line(_ earlier: OtpEarlier) -> Text {
        switch (earlier.field, earlier.text.isEmpty) {
        case (.service, false): Text("Service was \(earlier.text)")
        case (.account, false): Text("Account was \(earlier.text)")
        case (.note, false): Text("Note was \(earlier.text)")
        case (.service, true): Text("Service was empty")
        case (.account, true): Text("Account was empty")
        case (.note, true): Text("Note was empty")
        }
    }

    private func use(_ earlier: OtpEarlier) {
        let id = item.id
        Task { await app.tryChange { try $0.useEarlier(id: id, earlier: earlier) } }
    }

    private func keep() {
        let id = item.id
        Task { await app.tryChange { try $0.clearEarlier(id: id) } }
    }
}
