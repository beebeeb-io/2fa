import SwiftUI

/// "From Pass": codes that are kept in Beebeeb Pass, under the own ones. The list and Search use the same one.
struct PassSection: View {
    @Environment(\.theme) private var t
    let items: [OtpItem]
    /// The line that says where they are changed.
    var explains = false

    var body: some View {
        Section {
            ForEach(items, id: \.id) { CodeCell(item: $0, isFromPass: true).selectionDisabled() }
        } header: {
            VStack(alignment: .leading, spacing: 2) {
                Text("From Pass").font(.headline).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                if explains {
                    Text("You change these codes in Beebeeb Pass.").font(.subheadline).foregroundStyle(t.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .textCase(nil)
        }
        .listSectionSeparator(.hidden)
    }
}
