import SwiftUI

/// One code in a list, with its tap, its menu and its swipe. Codes and Search use the same one.
/// One from Pass can only be copied.
struct CodeCell: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    let item: OtpItem
    var isFromPass = false
    /// While selecting, the list takes the taps.
    var editing = false
    var selected = false
    var onSelect: () -> Void = {}

    var body: some View {
        let face = app.face(item)
        CodeListRow(item: item, face: face, editing: editing,
                    onActivate: { if editing { onSelect() } else { app.copy(item) } },
                    onRefresh: isCounter && !isFromPass ? { Task { await app.makeCounterCode(item) } } : nil)
            .accessibilityAddTraits(selected ? .isSelected : [])
            .gesture(TapGesture().onEnded { app.copy(item) }, isEnabled: !editing)
            .contextMenu { if !editing { menu } }
            .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                if !editing, !isFromPass {
                    Button("Move to Trash", systemImage: "trash") { trash() }
                        .tint(t.red).accessibilityIdentifier("code-swipe-trash")
                }
            }
            .listRowInsets(EdgeInsets(top: Space.md, leading: Space.lg, bottom: Space.sm, trailing: Space.lg))
            .listRowBackground(isTinted ? t.tile : Color(.systemBackground))
            .animation(.easeOut(duration: 0.25), value: isTinted)
    }

    @ViewBuilder private var menu: some View {
        Button("Copy code", systemImage: "square.on.square") { app.copy(item) }
            .accessibilityIdentifier("code-menu-copy")
        if !isFromPass { ownMenu }
    }

    /// What only an own code has.
    @ViewBuilder private var ownMenu: some View {
        Button(item.favorite ? "Remove from favorites" : "Add to favorites", systemImage: item.favorite ? "star.slash" : "star") {
            Task { await app.setFavorite(item, !item.favorite) }
        }
        .accessibilityIdentifier("code-menu-favorite")
        Button("Move to group", systemImage: "folder") { app.open(.moveToGroup([item.id])) }
            .accessibilityIdentifier("code-menu-group")
        Button("Edit", systemImage: "pencil") { app.open(.edit(item.id)) }
            .accessibilityIdentifier("code-menu-edit")
        Button("Details", systemImage: "info.circle") { showDetails() }
            .accessibilityIdentifier("code-menu-details")
        Divider()
        Button("Move to Trash", systemImage: "trash", role: .destructive) { trash() }
            .accessibilityIdentifier("code-menu-trash")
    }

    private var isCounter: Bool { if case .hotp = item.options.kind { true } else { false } }
    private var isTinted: Bool { !editing && (app.copiedId == item.id || app.justAdded == item.id) }

    private func showDetails() {
        if app.tab == .search { app.searchPath.append(.detail(item.id)) } else { app.codesPath.append(.detail(item.id)) }
    }

    private func trash() {
        let id = item.id
        Task { await app.moveToTrash([id]) }
    }
}
