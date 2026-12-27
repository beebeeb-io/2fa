import SwiftUI

/// The search tab, `.searchable` included.
struct SearchScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @State private var text = ""
    /// Read when the page opens: a row that is tapped does not jump to the top under the finger.
    @State private var recent: [String] = []

    var body: some View {
        let query = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let items = query.isEmpty ? recent.compactMap(app.itemToCopy) : app.found(query)
        let fromPass = query.isEmpty ? [] : app.foundFromPass(query)
        Group {
            if !query.isEmpty, items.isEmpty, fromPass.isEmpty {
                ScrollView {
                    PageMessage(icon: Image(systemName: "magnifyingglass"), title: "No results for “\(query)”",
                                text: "Check the spelling, or look in the Trash.")
                        .padding(.top, 60).padding(.bottom, Space.xl)
                }
                .scrollBounceBehavior(.basedOnSize)
                .accessibilityIdentifier("search-nothing")
            } else {
                List {
                    if query.isEmpty {
                        if !items.isEmpty {
                            Section { rows(items) } header: {
                                Text("Copied last").font(.headline).foregroundStyle(t.text).textCase(nil).accessibilityAddTraits(.isHeader)
                            }
                            .listSectionSeparator(.hidden)
                        }
                    } else {
                        if !items.isEmpty { Section { rows(items) }.listSectionSeparator(.hidden) }
                        if !fromPass.isEmpty { PassSection(items: fromPass) }
                    }
                }
                .listStyle(.plain)
                .scrollContentBackground(.hidden)
                .accessibilityIdentifier("search-list")
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Color(.systemBackground))
        .navigationTitle("Search")
        .searchable(text: $text, prompt: Text("Search"))
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .watchesCodes()
        .onAppear { recent = app.settings.copiedLast }
        .onChange(of: app.tab) { _, _ in recent = app.settings.copiedLast }
        .onChange(of: query.isEmpty) { _, _ in recent = app.settings.copiedLast }
    }

    private func rows(_ items: [OtpItem]) -> some View {
        ForEach(items, id: \.id) { CodeCell(item: $0, isFromPass: app.item($0.id) == nil) }
    }
}
