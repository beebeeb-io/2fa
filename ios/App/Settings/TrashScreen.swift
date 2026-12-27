import SwiftUI

/// The Trash. Codes are not shown here.
struct TrashScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        Group {
            if app.snapshot.trash.isEmpty {
                ScrollView { PageMessage(icon: Image(systemName: "trash"), title: "The Trash is empty", onGrey: true).padding(.top, 120) }
                    .scrollBounceBehavior(.basedOnSize)
                    .background(t.bg)
            } else {
                list
            }
        }
        .navigationTitle("Trash")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !app.snapshot.trash.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Empty", role: .destructive) { deleteForever(app.snapshot.trash) }
                        .tint(t.redText)
                        .accessibilityIdentifier("trash-empty")
                }
            }
        }
    }

    private var list: some View {
        List {
            Section {
                ForEach(app.snapshot.trash, id: \.id, content: row)
            } header: {
                Text("Codes stay here for 30 days.").font(.subheadline).textCase(nil).listText()
            }
        }
        .bbList(t)
    }

    private func row(_ item: OtpItem) -> some View {
        Menu {
            Button { restore(item) } label: { Label("Restore", systemImage: "arrow.uturn.backward") }
                .accessibilityIdentifier("trash-restore")
            Button(role: .destructive) { deleteForever([item]) } label: { Label("Delete forever", systemImage: "trash") }
                .accessibilityIdentifier("trash-delete")
        } label: {
            ItemRow(letter: item.letter, tone: item.tone, service: item.service, account: item.account, sub: typeSize.isAccessibilitySize ? daysLeft(item) : nil) {
                if !typeSize.isAccessibilitySize, let days = daysLeft(item) {
                    Text(verbatim: days).font(.footnote).foregroundStyle(t.textSecondary)
                }
                Image(systemName: "ellipsis").font(.body.weight(.medium)).foregroundStyle(t.textSecondary)
                    .frame(minWidth: 32, minHeight: 32).accessibilityHidden(true)
            }
        }
        .menuStyle(.button).buttonStyle(.plain)
        .accessibilityIdentifier("trash-row-\(item.id)")
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            Button { deleteForever([item]) } label: { Label("Delete forever", systemImage: "trash") }
                .tint(t.red).accessibilityIdentifier("trash-swipe-delete")
        }
        .swipeActions(edge: .leading) {
            Button { restore(item) } label: { Label("Restore", systemImage: "arrow.uturn.backward") }
                .tint(t.textSecondary).accessibilityIdentifier("trash-swipe-restore")
        }
    }

    private func daysLeft(_ item: OtpItem) -> String? {
        switch item.trashDaysLeft {
        case nil: nil
        case 0?: String(localized: "Less than a day left")
        case 1?: String(localized: "1 day left")
        case let days?: String(localized: "\(Int(days)) days left")
        }
    }

    private func restore(_ item: OtpItem) { Task { await app.restore([item.id]) } }

    /// The question, then the proof (`AppModel.deleteForever` asks it).
    private func deleteForever(_ items: [OtpItem]) {
        guard let first = items.first else { return }
        let ids = items.map(\.id)
        let title: String, text: String
        if items.count == 1 {
            title = String(localized: "Delete “\(first.service)” forever?")
            text = String(localized: "Without this code you may not get into \(first.service). Turn off two-factor authentication there first, or keep its backup codes.")
        } else {
            title = String(localized: "Delete \(items.count) codes forever?")
            let names = Array(Set(items.map(\.service))).sorted()
            text = names.count <= 3
                ? String(localized: "Without these codes you may not get into \(names.formatted(.list(type: .and))). Turn off two-factor authentication there first, or keep their backup codes.")
                : String(localized: "Without these codes you may not get into those services. Turn off two-factor authentication there first, or keep their backup codes.")
        }
        Task {
            guard await Ask.yes(title, text, button: String(localized: "Delete"), red: true) else { return }
            await app.deleteForever(ids)
        }
    }
}
