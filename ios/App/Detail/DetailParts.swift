import SwiftUI

/// The cross at the top left of a sheet.
struct SheetCloseItem: ToolbarContent {
    let id: String
    let action: () -> Void

    var body: some ToolbarContent {
        ToolbarItem(placement: .cancellationAction) {
            Button(action: action) { Image(systemName: "xmark") }
                .accessibilityLabel(Text("Close")).accessibilityIdentifier(id)
        }
    }
}

/// A group as a row: its name, and a value at the end when there is one.
struct GroupLine<Trailing: View>: View {
    @Environment(\.theme) private var t
    let name: String
    var value: String? = nil
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        HStack(spacing: Space.md) {
            IconTile(icon: "folder")
            AdaptiveStack(spacing: Space.sm) {
                Text(verbatim: name).font(.body).foregroundStyle(t.text).frame(maxWidth: .infinity, alignment: .leading)
                if let value { Text(verbatim: value).font(.body).foregroundStyle(t.textSecondary).fixedSize() }
            }
            .multilineTextAlignment(.leading)
            trailing()
        }
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}
