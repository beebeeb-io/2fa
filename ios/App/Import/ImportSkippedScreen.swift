import SwiftUI

/// What was skipped and why.
struct ImportSkippedScreen: View {
    @Environment(\.theme) private var t
    let skipped: [OtpSkipped]
    /// Codes the person left unchecked.
    var left: [OtpImportRow] = []

    var body: some View {
        List {
            if !skipped.isEmpty {
                Section {
                    ForEach(Array(skipped.enumerated()), id: \.offset) { index, code in
                        row(code.name, code.reason.text).accessibilityIdentifier("skipped-\(index)")
                    }
                }
            }
            if !left.isEmpty {
                Section {
                    ForEach(left, id: \.index) { code in
                        row([code.service, code.account].filter { !$0.isEmpty }.joined(separator: ", "), "Not chosen.")
                            .accessibilityIdentifier("left-\(code.index)")
                    }
                }
            }
        }
        .bbList(t)
        .navigationTitle(Text("Skipped")).navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("import-skipped-screen")
    }

    private func row(_ name: String, _ reason: LocalizedStringResource) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Group { if name.isEmpty { Text("No name") } else { Text(verbatim: name) } }
                .font(.body).foregroundStyle(t.text).fitLines(2)
            Text(reason).font(.subheadline).foregroundStyle(t.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}
