import SwiftUI

/// It is in.
struct ImportDoneScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    let result: ImportResult
    let onShow: () -> Void

    private var restoring: Bool { result.source == .beebeebBackup }
    private var added: Int { Int(result.report.added) }
    private var restored: Int { Int(result.report.restored) }
    private var here: Int { Int(result.report.alreadyHere) }

    /// Codes that still exist only in the other app. What was deleted there does not count.
    private var onlyThere: Int { result.skipped.filter { $0.reason != .deletedThere }.count + result.left.count }

    var body: some View {
        DoneScreen(title: title) {
            if !lines.isEmpty {
                VStack(spacing: 2) {
                    ForEach(lines, id: \.self) { Text(verbatim: $0) }
                }
                .font(.body).foregroundStyle(t.textSecondary).multilineTextAlignment(.center)
            }
            if !restoring { advice }
        } actions: {
            MainButton("Show my codes", id: "import-show", action: onShow)
            if !restoring {
                SecondButton("Make a backup file", id: "import-backup") { Task { await app.makeBackup() } }
            }
        }
        .navigationBarBackButtonHidden(true)
        .toolbarTitleDisplayMode(.inline)
        .accessibilityElement(children: .contain).accessibilityIdentifier("import-done")
    }

    @ViewBuilder private var advice: some View {
        if onlyThere == 0 {
            Card {
                Text("Try one code at its service before you delete the other app. Then delete the export file.")
                    .font(.subheadline).foregroundStyle(t.text).fixedSize(horizontal: false, vertical: true)
            }
        } else {
            VStack(alignment: .leading, spacing: Space.md) {
                Note(warning, tone: .orange, icon: "exclamationmark.triangle")
                NavigationLink(value: ImportStep.skipped(result.skipped.filter { $0.reason != .deletedThere }, result.left)) {
                    Card {
                        HStack(spacing: Space.md) {
                            Text("See which").font(.body).foregroundStyle(t.text).frame(maxWidth: .infinity, alignment: .leading)
                            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(t.textTertiary)
                                .accessibilityHidden(true)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(PressStyle()).accessibilityIdentifier("import-see-which")
                Text("Delete the export file when you're done.").font(.footnote).foregroundStyle(t.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var warning: LocalizedStringResource {
        if result.source == .plainLinks {
            return onlyThere == 1 ? "Don't delete the other app yet: 1 code is only there."
                                  : "Don't delete the other app yet: \(onlyThere) codes are only there."
        }
        return onlyThere == 1 ? "Don't delete \(result.source.title) yet: 1 code is only there."
                              : "Don't delete \(result.source.title) yet: \(onlyThere) codes are only there."
    }

    private var title: String {
        // Only codes from the Trash: nothing was added, they came back.
        if restoring || (added == 0 && restored > 0) {
            let count = added + restored
            return count == 1 ? String(localized: "1 code restored") : String(localized: "\(count) codes restored")
        }
        return added == 1 ? String(localized: "1 code imported") : String(localized: "\(added) codes imported")
    }

    private var lines: [String] {
        var lines: [String] = []
        if here > 0 { lines.append(here == 1 ? String(localized: "1 was already here.") : String(localized: "\(here) were already here.")) }
        if restored > 0 {
            lines.append(restored == 1 ? String(localized: "1 came back from the Trash.") : String(localized: "\(restored) came back from the Trash."))
        }
        let skipped = result.skipped.count
        if skipped > 0 { lines.append(skipped == 1 ? String(localized: "1 was skipped.") : String(localized: "\(skipped) were skipped.")) }
        return lines
    }
}
