import SwiftUI

/// The groups.
struct GroupsScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @State private var naming: GroupNameTask?
    @State private var deleting: OtpGroup?
    @State private var asksToDelete = false
    @State private var editMode = EditMode.inactive
    /// The new order until the vault has it, so that a dropped row does not jump back.
    @State private var dropped: [String]?

    private var editing: Bool { editMode.isEditing }

    private var groups: [OtpGroup] {
        guard let dropped else { return app.snapshot.groups }
        return dropped.compactMap { id in app.snapshot.groups.first { $0.id == id } }
    }

    var body: some View {
        Group {
            if app.snapshot.groups.isEmpty { empty } else { list }
        }
        .navigationTitle("Groups").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !app.snapshot.groups.isEmpty {
                ToolbarItem(placement: .primaryAction) {
                    Button { withAnimation { editMode = editing ? .inactive : .active } } label: { editing ? Text("Done") : Text("Edit") }
                        .accessibilityIdentifier("groups-edit")
                }
            }
        }
        .environment(\.editMode, $editMode)
        .onChange(of: app.snapshot.groups.isEmpty) { _, none in if none { editMode = .inactive } }
        .groupNameDialog($naming)
        .alert(Text("Delete “\(deleting?.name ?? "")”?"), isPresented: $asksToDelete, presenting: deleting) { group in
            Button("Cancel", role: .cancel) {}.accessibilityIdentifier("group-delete-cancel")
            Button("Delete", role: .destructive) { delete(group.id) }.accessibilityIdentifier("group-delete-confirm")
        } message: { group in
            if group.count == 1 {
                Text("Its code stays, without a group.")
            } else if group.count > 1 {
                Text("Its \(Int(group.count)) codes stay, without a group.")
            }
        }
    }

    private var empty: some View {
        ScrollView {
            PageMessage(icon: Image(systemName: "folder"), title: "No groups yet", text: "Put codes for work and home apart.", onGrey: true) {
                MainButton("New group", id: "groups-new") { naming = .new }.frame(maxWidth: 220)
            }
        }
        .defaultScrollAnchor(.center, for: .alignment)
        .scrollBounceBehavior(.basedOnSize)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(t.bg)
    }

    private var list: some View {
        List {
            Section {
                ForEach(groups, id: \.id) { group in row(group) }
                    .onMove(perform: editing ? move : nil)
            }
            if !editing {
                Section {
                    Button { naming = .new } label: { CardRow("New group", icon: "plus") }.accessibilityIdentifier("groups-new")
                }
            }
        }
        .bbList(t)
        .accessibilityIdentifier("groups")
    }

    @ViewBuilder private func row(_ group: OtpGroup) -> some View {
        let codes = group.count == 1 ? String(localized: "1 code") : String(localized: "\(Int(group.count)) codes")
        let line = GroupLine(name: group.name, value: codes) { EmptyView() }
        if editing {
            line.accessibilityIdentifier("group-\(group.id)")
        } else {
            line
                .contextMenu {
                    Button { rename(group) } label: { Label("Rename", systemImage: "pencil") }.accessibilityIdentifier("group-rename")
                    Divider()
                    Button(role: .destructive) { ask(group) } label: { Label("Delete", systemImage: "trash") }.accessibilityIdentifier("group-delete")
                }
                .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                    // No destructive role: the row would leave before the question is answered.
                    Button { ask(group) } label: { Label("Delete", systemImage: "trash") }.tint(t.red)
                    Button { rename(group) } label: { Label("Rename", systemImage: "pencil") }.tint(.gray)
                }
                .accessibilityIdentifier("group-\(group.id)")
        }
    }

    private func rename(_ group: OtpGroup) { naming = .rename(id: group.id, name: group.name) }

    private func ask(_ group: OtpGroup) {
        deleting = group
        asksToDelete = true
    }

    private func delete(_ id: String) {
        Task { await app.tryChange { try $0.deleteGroup(id: id) } }
    }

    private func move(_ from: IndexSet, _ to: Int) {
        guard let first = from.first else { return }
        var order = groups.map(\.id)
        let id = order[first]
        order.move(fromOffsets: from, toOffset: to)
        guard let place = order.firstIndex(of: id) else { return }
        let after = place > 0 ? order[place - 1] : nil
        dropped = order
        Task {
            await app.tryChange { try $0.moveGroup(id: id, after: after) }
            if dropped == order { dropped = nil }
        }
    }
}
