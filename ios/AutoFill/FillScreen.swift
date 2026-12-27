import SwiftUI

/// The codes AutoFill can fill. Names only: no digits are made before the person picked one and answered the lock.
@MainActor @Observable
final class FillList {
    enum Stage { case loading, ready, trouble(title: LocalizedStringResource, text: LocalizedStringResource?, again: Bool) }

    private(set) var stage = Stage.loading
    private(set) var items: [OtpItem] = []
    private(set) var suggested: [OtpItem] = []
    private var groups: [String: String] = [:]
    private let site: AskingSite

    init(site: AskingSite) { self.site = site }

    func load() async {
        do {
            let found = try await VaultBox.shared.runIfMade { $0.snapshot() }
            items = found?.items ?? []
            groups = Dictionary((found?.groups ?? []).map { ($0.id, $0.name) }, uniquingKeysWith: { first, _ in first })
            suggested = site.suggested(from: items)
            stage = .ready
        } catch OtpError.WrongVaultKey {
            stage = .trouble(title: "Your codes can't be opened on this phone", text: nil, again: false)
        } catch OtpError.Damaged {
            stage = .trouble(title: "The file with your codes is damaged", text: nil, again: false)
        } catch OtpError.NewerVersion {
            stage = .trouble(title: "Update Beebeeb 2FA", text: "Your codes were saved by a newer version of the app.", again: false)
        } catch {
            stage = .trouble(title: "Your codes can't be read right now", text: "They are still on this phone.", again: true)
        }
    }

    var others: [OtpItem] {
        let ids = Set(suggested.map(\.id))
        return items.filter { !ids.contains($0.id) }
    }

    /// Looks in service, account, note and the name of the group.
    func found(_ text: String) -> [OtpItem] {
        let words = text.split(whereSeparator: \.isWhitespace).map(String.init)
        return items.filter { item in
            let fields = [item.service, item.account, item.note, item.groupId.flatMap { groups[$0] } ?? ""]
            return words.allSatisfy { word in fields.contains { $0.localizedStandardContains(word) } }
        }
    }
}

/// Our list in the system's sheet: what fits this site first, then everything else.
struct FillScreen: View {
    @Environment(\.theme) private var t
    let list: FillList
    /// False when the code could not be filled.
    let onPick: (OtpItem) async -> Bool
    let onCancel: () -> Void

    @State private var search = ""
    @State private var filling: String?
    @State private var failed = false

    private var query: String { search.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            content
                .navigationTitle(Text(verbatim: "Beebeeb 2FA")).navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(action: onCancel) { Image(systemName: "xmark") }
                            .accessibilityLabel(Text("Close")).accessibilityIdentifier("autofill-cancel")
                    }
                }
        }
        .task { await list.load() }
        .alert("Something went wrong. Try again.", isPresented: $failed) {
            Button("OK", role: .cancel) {}.accessibilityIdentifier("autofill-failed-ok")
        }
    }

    @ViewBuilder private var content: some View {
        switch list.stage {
        case .loading:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity).background(t.bg)
        case .trouble(let title, let text, let again):
            page {
                EmptyScreen(icon: "exclamationmark.lock", title: title, text: text) {
                    if again { MainButton("Try again", id: "autofill-again") { Task { await list.load() } } }
                }
            }
        case .ready where list.items.isEmpty:
            page {
                PageMessage(icon: Image("AppSymbol"), title: "No codes yet", text: "Add them in Beebeeb 2FA.", onGrey: true)
                    .padding(.top, 60)
            }
            .accessibilityIdentifier("autofill-empty")
        case .ready:
            codes
        }
    }

    private func page(@ViewBuilder _ inside: () -> some View) -> some View {
        ScrollView { inside() }.scrollBounceBehavior(.basedOnSize).background(t.bg)
    }

    private var codes: some View {
        List {
            if !query.isEmpty {
                Section { rows(list.found(query)) }
            } else if list.suggested.isEmpty {
                Section { rows(list.items) }
            } else {
                Section { rows(list.suggested) } header: { Text("Suggested").listText() }
                if !list.others.isEmpty {
                    Section { rows(list.others) } header: { Text("Other codes").listText() }
                }
            }
        }
        .bbList(t)
        .overlay {
            if !query.isEmpty, list.found(query).isEmpty {
                EmptyScreen(icon: "magnifyingglass", title: "No results for “\(query)”")
            }
        }
        .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always))
        .autocorrectionDisabled().textInputAutocapitalization(.never)
        .accessibilityIdentifier("autofill-list")
    }

    private func rows(_ items: [OtpItem]) -> some View {
        ForEach(items, id: \.id) { item in
            Button { pick(item) } label: {
                ItemRow(letter: item.letter, tone: item.tone, service: item.service, account: item.account) {
                    if filling == item.id { ProgressView() }
                }
            }
            .disabled(filling != nil)
            .accessibilityHint(Text("Fills the code"))
            .accessibilityIdentifier("autofill-code")
        }
    }

    private func pick(_ item: OtpItem) {
        guard filling == nil else { return }
        filling = item.id
        Task {
            if await !onPick(item) { failed = true }
            filling = nil
        }
    }
}

/// Behind the lock's question for a code that was picked above the keyboard.
struct FillCover: View {
    @Environment(\.theme) private var t
    var body: some View {
        ZStack {
            t.bg.ignoresSafeArea()
            Image("AppSymbol").resizable().scaledToFit().frame(width: 72, height: 72).foregroundStyle(t.text)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "Beebeeb 2FA"))
        .accessibilityIdentifier("autofill-cover")
    }
}
