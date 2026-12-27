import SwiftUI

/// The list with its chips, banner, menu, + and the empty page.
struct CodesScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var editing = false
    @State private var selected: Set<String> = []
    /// The order of a part that was just dragged, until the vault has it.
    @State private var dragged: [String] = []

    var body: some View {
        Group {
            if hasCodes { scrollingList } else { CodesEmptyView() }
        }
        .navigationTitle(editing ? Text("\(selected.count) selected") : Text("Codes"))
        .navigationBarTitleDisplayMode(editing ? .inline : .large)
        .toolbar { bar }
        .toolbar(editing ? .hidden : .visible, for: .tabBar)
        .watchesCodes()
        .onChange(of: app.snapshot.version) { _, _ in
            selected.formIntersection(app.list.map(\.id))
            if app.list.isEmpty { stopEditing() }
        }
        .onChange(of: app.tab) { _, tab in if tab != .codes { stopEditing() } }
    }

    /// Own ones, or only codes from Pass.
    private var hasCodes: Bool { !app.snapshot.items.isEmpty || !app.fromPass.isEmpty }

    // MARK: the list

    /// A new code goes to the end; the list brings it into view.
    private var scrollingList: some View {
        ScrollViewReader { page in
            list.onChange(of: app.justAdded, initial: true) { _, id in
                guard let id else { return }
                Task {
                    // The list may still be taking in the new row, or another group.
                    try? await Task.sleep(for: .milliseconds(100))
                    withAnimation(still ? nil : .default) { page.scrollTo(id, anchor: .center) }
                }
            }
        }
    }

    private var list: some View {
        let favorites = placed(app.favorites), others = placed(app.others), fromPass = app.fromPass
        return List(selection: $selected) {
            if !editing { top }
            if favorites.isEmpty {
                if !others.isEmpty { Section { rows(others) }.listSectionSeparator(.hidden) }
            } else {
                Section { rows(favorites) } header: { heading("Favorites") }.listSectionSeparator(.hidden)
                if !others.isEmpty {
                    Section { rows(others) } header: { heading("Other codes") }.listSectionSeparator(.hidden)
                }
            }
            if !editing, app.group == nil, !fromPass.isEmpty { PassSection(items: fromPass, explains: true) }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .background(Color(.systemBackground))
        .environment(\.editMode, .constant(editing ? .active : .inactive))
        .refreshable { await app.refresh() }
        .safeAreaInset(edge: .bottom, spacing: 0) { if editing { selectionBar } }
        .accessibilityIdentifier("codes-list")
    }

    @ViewBuilder private var top: some View {
        if !app.snapshot.groups.isEmpty {
            GroupChips().topRow(EdgeInsets(top: 0, leading: 0, bottom: Space.xs, trailing: 0))
        }
        if app.account.hasNote {
            GateAccountBanner().topRow(EdgeInsets(top: Space.xs, leading: Space.lg, bottom: Space.sm, trailing: Space.lg))
        }
        if let banner = app.banner {
            CodesBannerView(banner: banner).topRow(EdgeInsets(top: Space.xs, leading: Space.lg, bottom: Space.sm, trailing: Space.lg))
        }
        if app.list.isEmpty, app.group != nil {
            emptyGroup.topRow(EdgeInsets(top: 120, leading: 0, bottom: Space.xl, trailing: 0))
        } else if app.settings.hideCodes {
            Text("Tap a row to show and copy its code.").font(.subheadline).foregroundStyle(t.textSecondary)
                .topRow(EdgeInsets(top: Space.xs, leading: Space.lg, bottom: Space.sm, trailing: Space.lg))
        }
    }

    @ViewBuilder private var emptyGroup: some View {
        if let id = app.group, let name = app.groupName(id) {
            PageMessage(icon: Image(systemName: "folder"), title: "No codes in \(name)") {
                MainButton("Add codes", id: "group-add-codes") { app.open(.addToGroup(id)) }.frame(maxWidth: 220)
            }
        }
    }

    private func heading(_ title: LocalizedStringResource) -> some View {
        Text(title).font(.headline).foregroundStyle(t.text).textCase(nil).accessibilityAddTraits(.isHeader)
    }

    private func rows(_ items: [OtpItem]) -> some View {
        // Outside editing a drag would get in the way of holding a row for its menu. By name there is nothing to arrange.
        let move: ((IndexSet, Int) -> Void)? = editing && app.settings.order == .own ? { from, to in self.move(items, from: from, to: to) } : nil
        return ForEach(items, id: \.id) { item in
            CodeCell(item: item, editing: editing, selected: editing && selected.contains(item.id)) { toggle(item.id) }
        }
        .onMove(perform: move)
    }

    // MARK: arranging and selecting

    private func toggle(_ id: String) {
        if selected.contains(id) { selected.remove(id) } else { selected.insert(id) }
    }

    private func stopEditing() {
        guard editing else { return }
        withAnimation { editing = false }
        selected = []
    }

    private func placed(_ items: [OtpItem]) -> [OtpItem] {
        guard !dragged.isEmpty, items.count == dragged.count, Set(items.map(\.id)) == Set(dragged) else { return items }
        return dragged.compactMap { id in items.first { $0.id == id } }
    }

    private func move(_ items: [OtpItem], from: IndexSet, to: Int) {
        var ids = items.map(\.id)
        let moving = from.map { ids[$0] }
        ids.move(fromOffsets: from, toOffset: to)
        let steps: [(id: String, after: String?)] = moving.map { id in
            let place = ids.firstIndex(of: id) ?? 0
            return (id, place > 0 ? ids[place - 1] : nil)
        }
        let order = ids
        dragged = order
        Task {
            await app.tryChange { vault in
                for step in steps { try vault.moveItem(id: step.id, after: step.after) }
            }
            if dragged == order { dragged = [] }
        }
    }

    /// In the order of the list.
    private var chosen: [OtpItem] { app.list.filter { selected.contains($0.id) } }

    private var selectionBar: some View {
        HStack(spacing: 0) {
            barButton("Favorites", icon: "star", id: "select-favorites") {
                let items = chosen
                let ids = items.map(\.id)
                // Only when all of them are favourites already, this takes them out.
                let on = !items.allSatisfy(\.favorite)
                Task { await app.tryChange { vault in for id in ids { try vault.setFavorite(id: id, on: on) } } }
            }
            barButton("Group", icon: "folder", id: "select-group") { app.open(.moveToGroup(chosen.map(\.id))) }
            barButton("Trash", icon: "trash", red: true, id: "select-trash") {
                let ids = chosen.map(\.id)
                Task { await app.moveToTrash(ids) }
            }
        }
        .padding(.vertical, Space.xs)
        .glassEffect(.regular, in: Capsule())
        .padding(.horizontal, Space.xl).padding(.bottom, Space.xs)
    }

    private func barButton(_ title: LocalizedStringResource, icon: String, red: Bool = false, id: String, action: @escaping () -> Void) -> some View {
        Button {
            action()
            stopEditing()
        } label: {
            VStack(spacing: 3) {
                Image(systemName: icon).font(.title3).accessibilityHidden(true)
                Text(title).font(.caption2.weight(.medium)).lineLimit(1).minimumScaleFactor(0.5)
            }
            .foregroundStyle(red ? t.redText : t.text)
            .frame(maxWidth: .infinity, minHeight: 50).contentShape(Rectangle())
        }
        .buttonStyle(PressStyle())
        .disabled(selected.isEmpty).opacity(selected.isEmpty ? 0.4 : 1)
        .accessibilityIdentifier(id)
    }

    // MARK: the bar at the top

    @ToolbarContentBuilder private var bar: some ToolbarContent {
        if editing {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Done") { stopEditing() }.accessibilityIdentifier("select-done")
            }
        } else if hasCodes {
            ToolbarItem(placement: .topBarTrailing) { moreMenu }
            ToolbarSpacer(.fixed, placement: .topBarTrailing)
            ToolbarItem(placement: .topBarTrailing) {
                // An empty group has its own yellow button.
                if app.list.isEmpty, app.group != nil {
                    addMenu(ink: t.text)
                } else {
                    addMenu(ink: t.accentTextOn).menuStyle(.button).buttonStyle(.glassProminent).tint(t.accent)
                }
            }
        }
    }

    private func addMenu(ink: Color) -> some View {
        Menu { AddMenu() } label: {
            Image(systemName: "plus").foregroundStyle(ink)
        }
        .accessibilityLabel(Text("Add")).accessibilityIdentifier("codes-add")
    }

    private var moreMenu: some View {
        @Bindable var settings = app.settings
        return Menu {
            Button("Edit", systemImage: "checkmark.circle") { withAnimation { editing = true } }
                .disabled(app.list.isEmpty).accessibilityIdentifier("codes-edit")
            Menu("Order", systemImage: "arrow.up.arrow.down") {
                Picker("Order", selection: $settings.order) {
                    Text("Own order").tag(PhoneSettings.Order.own)
                    Text("By name").tag(PhoneSettings.Order.name)
                }
                .pickerStyle(.inline).labelsHidden()
            }
            .accessibilityIdentifier("codes-order")
            Button("Groups", systemImage: "folder") { app.codesPath.append(.groups) }
                .accessibilityIdentifier("codes-groups")
            Toggle("Hide codes", systemImage: "eye.slash", isOn: $settings.hideCodes)
                .accessibilityIdentifier("codes-hide")
        } label: {
            Image(systemName: "ellipsis")
        }
        .accessibilityLabel(Text("More")).accessibilityIdentifier("codes-more")
    }
}

private extension View {
    /// What stands above the codes and is no row of its own.
    func topRow(_ insets: EdgeInsets) -> some View {
        listRowInsets(insets).listRowSeparator(.hidden).listRowBackground(Color(.systemBackground)).selectionDisabled()
    }
}
