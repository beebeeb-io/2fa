import SwiftUI

/// All and the groups, above the list.
struct GroupChips: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        ScrollView(.horizontal) {
            HStack(spacing: Space.sm) {
                GroupChip(title: Text("All"), on: app.group == nil, id: "chip-all") { app.group = nil }
                ForEach(app.snapshot.groups, id: \.id) { group in
                    GroupChip(title: Text(verbatim: group.name), on: app.group == group.id, id: "chip-group") { app.group = group.id }
                }
            }
            .padding(.horizontal, Space.lg)
        }
        .scrollIndicators(.hidden)
        .accessibilityElement(children: .contain).accessibilityLabel(Text("Groups"))
    }
}

private struct GroupChip: View {
    @Environment(\.theme) private var t
    let title: Text
    let on: Bool
    let id: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            title.font(.subheadline.weight(.medium)).lineLimit(1)
                .foregroundStyle(on ? Color(.systemBackground) : t.text)
                .padding(.horizontal, 14).padding(.vertical, 6)
                .frame(minHeight: 34)
                .background(on ? t.text : t.tile, in: Capsule())
                .padding(.vertical, 5)
                .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle())
        .accessibilityAddTraits(on ? .isSelected : [])
        .accessibilityIdentifier(id)
    }
}
