import SwiftUI

/// The texts of a code.
struct EditCodeScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss
    let id: String

    private enum Field { case service, account, note }

    /// The code as it was when this screen opened.
    @State private var before: OtpItem?
    @State private var service = ""
    @State private var account = ""
    @State private var note = ""
    @State private var groupId: String?
    @State private var newGroup: GroupNameTask?
    @State private var saving = false
    @State private var error: String?
    @FocusState private var field: Field?

    var body: some View {
        NavigationStack {
            PageScroll {
                VStack(alignment: .leading, spacing: Space.lg) {
                    LabelledField("Service", focused: field == .service) {
                        TextField("", text: $service).autocorrectionDisabled().textInputAutocapitalization(.words)
                            .submitLabel(.done).focused($field, equals: .service).accessibilityIdentifier("edit-service")
                    }
                    LabelledField("Account", focused: field == .account) {
                        TextField("", text: $account).autocorrectionDisabled().textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress).submitLabel(.done).focused($field, equals: .account)
                            .accessibilityIdentifier("edit-account")
                    }
                    LabelledField("Note", focused: field == .note) {
                        TextField("", text: $note, axis: .vertical).lineLimit(1...8).focused($field, equals: .note)
                            .accessibilityIdentifier("edit-note")
                    }
                    LabelledField("Group") { groupMenu }
                    Text("Use a new code when the service gives a new key.").font(.footnote).foregroundStyle(t.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    ErrorLine(text: error)
                }
            } bottom: { EmptyView() }
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle("Edit").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                SheetCloseItem(id: "edit-close") { dismiss() }
                ToolbarItem(placement: .confirmationAction) {
                    Button { save() } label: { Text("Save").fontWeight(.semibold).foregroundStyle(t.accentTextOn) }
                        .buttonStyle(.glassProminent).tint(t.accent)
                        .disabled(saving || before == nil || service.allSatisfy(\.isWhitespace))
                        .accessibilityIdentifier("edit-save")
                }
            }
        }
        .interactiveDismissDisabled(saving || isChanged)
        .groupNameDialog($newGroup) { groupId = $0 }
        .stops($service, at: TextLimit.name)
        .stops($account, at: TextLimit.name)
        .stops($note, at: TextLimit.note)
        .onAppear(perform: fill)
    }

    private var groupMenu: some View {
        let name = app.groupName(groupId) ?? String(localized: "None")
        return Menu {
            Picker("Group", selection: $groupId) {
                ForEach(app.snapshot.groups, id: \.id) { group in Text(verbatim: group.name).tag(Optional(group.id)) }
                Text("None").tag(String?.none)
            }
            .pickerStyle(.inline)
            Button { newGroup = .new } label: { Label("New group", systemImage: "plus") }
                .accessibilityIdentifier("edit-new-group")
        } label: {
            HStack(spacing: Space.sm) {
                Text(verbatim: name).foregroundStyle(t.text).frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(t.textSecondary)
                    .accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .accessibilityValue(Text(verbatim: name))
        .accessibilityIdentifier("edit-group")
    }

    private var isChanged: Bool {
        guard let before else { return false }
        return service != before.service || account != before.account || note != before.note || groupId != before.groupId
    }

    private func fill() {
        guard before == nil, let item = app.item(id) else { return }
        before = item
        service = item.service
        account = item.account
        note = item.note
        groupId = item.groupId
    }

    private func save() {
        guard let before, !saving else { return }
        let id = id, service = service, account = account, note = note, groupId = groupId
        saving = true
        error = nil
        Task {
            defer { saving = false }
            do {
                try await app.change { vault in
                    // What was not touched here keeps what the vault holds now: a sync that is still busy stores before the screen hears of it.
                    let now = vault.snapshot().items.first { $0.id == id } ?? before
                    try vault.edit(id: id, details: OtpDetails(service: service == before.service ? now.service : service,
                                                               account: account == before.account ? now.account : account,
                                                               note: note == before.note ? now.note : note,
                                                               groupId: groupId == before.groupId ? now.groupId : groupId,
                                                               favorite: now.favorite))
                }
                dismiss()
            } catch OtpError.Storage {
                error = String(localized: "Not saved. This phone may be full.")
            } catch let trouble {
                error = Words.text(for: trouble)
            }
        }
    }
}
