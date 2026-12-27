import SwiftUI

/// Choose a group.
struct MoveToGroupScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss
    let ids: [String]
    @State private var newGroup: GroupNameTask?
    @State private var moving = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(app.snapshot.groups, id: \.id) { group in
                        let chosen = isIn(group.id)
                        Button { move(to: group.id) } label: { GroupLine(name: group.name) { check(chosen) } }
                            .accessibilityAddTraits(chosen ? .isSelected : [])
                            .accessibilityIdentifier("move-group-\(group.id)")
                    }
                    let without = isIn(nil)
                    Button { move(to: nil) } label: {
                        HStack(spacing: Space.md) { CardRow("None", icon: "minus"); check(without) }.contentShape(Rectangle())
                    }
                    .accessibilityAddTraits(without ? .isSelected : [])
                    .accessibilityIdentifier("move-group-none")
                }
                Section {
                    Button { newGroup = .new } label: { CardRow("New group", icon: "plus") }
                        .accessibilityIdentifier("move-group-new")
                }
            }
            .bbList(t)
            .disabled(moving)
            .navigationTitle("Move to group").navigationBarTitleDisplayMode(.inline)
            .toolbar { SheetCloseItem(id: "move-group-close") { dismiss() } }
        }
        .presentationDetents([.medium, .large])
        .groupNameDialog($newGroup) { move(to: $0) }
    }

    @ViewBuilder private func check(_ on: Bool) -> some View {
        if on { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(t.text).accessibilityHidden(true) }
    }

    /// Whether every chosen code is in this group; nil is no group.
    private func isIn(_ groupId: String?) -> Bool {
        let items = ids.compactMap { app.item($0) }
        return !items.isEmpty && items.allSatisfy { $0.groupId == groupId }
    }

    private func move(to groupId: String?) {
        guard !moving else { return }
        if isIn(groupId) { dismiss(); return }
        let ids = ids
        moving = true
        Task {
            if await app.tryChange({ try $0.setGroup(ids: ids, groupId: groupId) }) { dismiss() }
            moving = false
        }
    }
}
