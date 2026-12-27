import SwiftUI

/// Add codes to a group.
struct AddToGroupScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss
    let groupId: String
    @State private var chosen: Set<String> = []
    @State private var saving = false
    @State private var error: String?

    /// Every code that is not in this group yet.
    private var items: [OtpItem] { app.sorted(app.snapshot.items.filter { $0.groupId != groupId }) }
    /// Without what a sync took away meanwhile.
    private var picks: [String] { items.map(\.id).filter(chosen.contains) }

    var body: some View {
        NavigationStack {
            Group {
                if items.isEmpty { nothing } else { list }
            }
            .navigationTitle("Add codes")
            .navigationSubtitle(Text(verbatim: app.groupName(groupId) ?? ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { SheetCloseItem(id: "add-to-group-close") { dismiss() } }
        }
        .interactiveDismissDisabled(saving)
        // Another phone can delete the group while this is open.
        .task(id: app.groupName(groupId) == nil) { if app.groupName(groupId) == nil { dismiss() } }
    }

    private var list: some View {
        List {
            ForEach(items, id: \.id) { item in
                let on = chosen.contains(item.id)
                Button { if on { chosen.remove(item.id) } else { chosen.insert(item.id) } } label: {
                    HStack(spacing: Space.md) {
                        CheckMark(on: on)
                        ItemRow(letter: item.letter, tone: item.tone, service: item.service, account: item.account)
                    }
                    .contentShape(Rectangle())
                }
                .accessibilityAddTraits(on ? .isSelected : [])
                .accessibilityIdentifier("add-to-group-\(item.id)")
            }
        }
        .bbList(t)
        .disabled(saving)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: Space.sm) {
                ErrorLine(text: error)
                MainButton(title, busy: saving, id: "add-to-group-save") { save() }.disabled(picks.isEmpty)
            }
            .padding(.horizontal, Space.lg).padding(.vertical, Space.sm)
            .frame(maxWidth: .infinity).background(t.bg)
        }
    }

    private var nothing: some View {
        ScrollView {
            if app.snapshot.items.isEmpty {
                PageMessage(icon: Image("AppSymbol"), title: "No codes yet", onGrey: true).padding(.vertical, Space.xxl)
            } else {
                EmptyScreen(icon: "folder", title: "All your codes are in this group")
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(t.bg)
    }

    private var title: LocalizedStringResource {
        switch picks.count {
        case 0: "Add codes"
        case 1: "Add 1 code"
        default: "Add \(picks.count) codes"
        }
    }

    private func save() {
        let ids = picks
        let groupId = groupId
        guard !ids.isEmpty, !saving else { return }
        saving = true
        error = nil
        Task {
            defer { saving = false }
            do {
                try await app.change { try $0.setGroup(ids: ids, groupId: groupId) }
                dismiss()
            } catch let trouble {
                error = Words.text(for: trouble)
            }
        }
    }
}
