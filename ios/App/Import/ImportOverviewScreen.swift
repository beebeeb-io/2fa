import SwiftUI

/// What is in it, and which codes come along.
struct ImportOverviewScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var size
    let found: OtpImport
    /// What the person asked for; once the file is read, its source decides.
    let restoring: Bool
    let onDone: (ImportResult) -> Void

    private struct Content: Sendable {
        let source: OtpSource
        let rows: [OtpImportRow]
        let skipped: [OtpSkipped]
    }

    @State private var content: Content?
    @State private var picks: Set<UInt32> = []
    @State private var keepGroups = true
    @State private var busy = false
    @State private var error: String?
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    private var isBackup: Bool { content.map { $0.source == .beebeebBackup } ?? restoring }

    var body: some View {
        Group {
            if let content { list(content) } else { loading }
        }
        .navigationTitle(isBackup ? Text("Restore") : Text("Import")).navigationBarTitleDisplayMode(.inline)
        .interactiveDismissDisabled(busy)
        .navigationBarBackButtonHidden(busy)
        .accessibilityElement(children: .contain).accessibilityIdentifier("import-overview")
        .task { if content == nil { await load() } }
    }

    private var loading: some View {
        ZStack {
            t.bg.ignoresSafeArea()
            if error != nil {
                VStack(spacing: Space.lg) {
                    ErrorLine(text: error)
                    MainButton("Try again", id: "import-load-again") { Task { await load() } }
                }
                .padding(.horizontal, Space.xl)
            } else {
                ProgressView()
            }
        }
    }

    private func list(_ content: Content) -> some View {
        ScrollViewReader { page in
            rows(content).onChange(of: error) { _, new in if new != nil { withAnimation { page.scrollTo("import-error", anchor: .bottom) } } }
        }
        .disabled(busy)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if !size.isAccessibilitySize {
                bottom.padding(.horizontal, Space.lg).padding(.vertical, Space.sm).background(t.bg)
            }
        }
    }

    private func rows(_ content: Content) -> some View {
        List {
            Section {
                if let error {
                    Note("\(error)", tone: .red, icon: "exclamationmark.triangle")
                        .listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                        .id("import-error").accessibilityIdentifier("import-error")
                }
            } header: {
                Text(heading(content.rows.count)).font(.title2.weight(.bold)).foregroundStyle(t.text).textCase(nil)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
            }
            Section {
                if content.rows.contains(where: { $0.group != nil }) {
                    Toggle(isOn: $keepGroups) { Text("Keep the groups").font(.body).foregroundStyle(t.text) }
                        .toggleStyle(.yellow).accessibilityIdentifier("import-keep-groups")
                }
                if !content.skipped.isEmpty {
                    NavigationLink(value: ImportStep.skipped(content.skipped, [])) {
                        CardRow(content.skipped.count == 1 ? "1 was skipped" : "\(content.skipped.count) were skipped")
                    }
                    .accessibilityIdentifier("import-skipped")
                }
            }
            Section {
                ForEach(content.rows, id: \.index) { one in
                    row(one).alignmentGuide(.listRowSeparatorLeading) { _ in
                        size.isAccessibilitySize ? 0 : (40 + 24) * min(scale, 1.6) + 2 * Space.md
                    }
                }
            }
            if size.isAccessibilitySize {
                Section { bottom }
                    .listRowInsets(EdgeInsets()).listRowBackground(Color.clear).listRowSeparator(.hidden)
            }
        }
        .listSectionSpacing(.compact)
        .bbList(t)
    }

    @ViewBuilder private func row(_ row: OtpImportRow) -> some View {
        if row.state == .alreadyHere {
            // Nothing to choose, so it is no button.
            AdaptiveStack(spacing: Space.sm) {
                HStack(spacing: Space.md) { CheckMark(on: false); item(row) }.opacity(0.45)
                Text("Already here").font(.subheadline).foregroundStyle(t.textSecondary)
            }
            .accessibilityElement(children: .combine).accessibilityIdentifier("import-row-\(row.index)")
        } else {
            let on = picks.contains(row.index)
            Button {
                if on { picks.remove(row.index) } else { picks.insert(row.index) }
            } label: {
                AdaptiveStack(spacing: Space.sm) {
                    HStack(spacing: Space.md) { CheckMark(on: on); item(row) }.opacity(!on && row.state == .inTrash ? 0.55 : 1)
                    if row.state == .inTrash { Text("In the Trash").font(.subheadline).foregroundStyle(t.textSecondary) }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
            .accessibilityIdentifier("import-row-\(row.index)")
        }
    }

    private func item(_ row: OtpImportRow) -> some View {
        ItemRow(letter: row.letter, tone: row.tone, service: row.service, account: row.account)
    }

    private var bottom: some View {
        MainButton(button(picks.count), busy: busy, id: "import-run") { Task { await bringIn() } }.disabled(picks.isEmpty)
    }

    private func heading(_ count: Int) -> LocalizedStringResource {
        if isBackup { return count == 1 ? "1 code in this backup file" : "\(count) codes in this backup file" }
        return count == 1 ? "1 code in this export" : "\(count) codes in this export"
    }

    private func button(_ count: Int) -> LocalizedStringResource {
        switch count {
        case 0: isBackup ? "Restore codes" : "Import codes"
        case 1: isBackup ? "Restore 1 code" : "Import 1 code"
        default: isBackup ? "Restore \(count) codes" : "Import \(count) codes"
        }
    }

    private func load() async {
        error = nil
        let found = found
        do {
            let new = try await app.box.run { Content(source: found.source(), rows: found.rows(vault: $0), skipped: found.skipped()) }
            picks = Set(new.rows.filter { $0.state == .new }.map(\.index))
            content = new
        } catch {
            self.error = Words.text(for: error)
        }
    }

    private func bringIn() async {
        guard let content, !busy, !picks.isEmpty else { return }
        busy = true
        defer { busy = false }
        error = nil
        do {
            let report = try await app.bringIn(found, picks: picks.sorted(), keepGroups: keepGroups)
            let left = content.rows.filter { $0.state == .new && !picks.contains($0.index) }
            onDone(ImportResult(report: report, source: content.source, skipped: content.skipped, left: left))
        } catch {
            let text = switch error {
            case OtpError.Storage: String(localized: "Not saved. This phone may be full.")
            case OtpError.TooMany: String(localized: "Not saved. 5,000 codes is the most.")
            default: Words.text(for: error)
            }
            self.error = text
            AccessibilityNotification.Announcement(text).post()
        }
    }
}
