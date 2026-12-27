import SwiftUI

/// A question that fills the screen: a large tile, a title and what it means, with the answers at the bottom.
struct QuestionPage<Answers: View>: View {
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var typeSize
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1
    let icon: String
    var orange = false
    let title: LocalizedStringResource
    var text: String? = nil
    @ViewBuilder let answers: () -> Answers

    var body: some View {
        let side = 72 * min(scale, 1.6)
        ScrollView {
            VStack(spacing: Space.xl) {
                Image(systemName: icon).font(.system(size: side * 0.42, weight: .medium))
                    .foregroundStyle(orange ? t.orangeText : t.textSecondary)
                    .frame(width: side, height: side)
                    .background(orange ? t.orangeTint : t.tile, in: RoundedRectangle(cornerRadius: side * 0.25, style: .continuous))
                    .accessibilityHidden(true)
                VStack(spacing: 6) {
                    Text(title).font(.title2.weight(.bold)).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                    if let text { Text(verbatim: text).font(.body).foregroundStyle(t.textSecondary) }
                }
                .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                // At very large text the answers scroll along.
                if typeSize.isAccessibilitySize { VStack(spacing: Space.sm, content: answers) }
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, Space.xl).padding(.top, 88).padding(.bottom, Space.lg)
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if !typeSize.isAccessibilitySize {
                VStack(spacing: Space.sm, content: answers)
                    .padding(.horizontal, Space.lg).padding(.vertical, Space.sm)
                    .frame(maxWidth: .infinity).background(Color(.systemBackground))
            }
        }
        .background(Color(.systemBackground))
    }
}

extension View {
    /// The last question before the code of the person's own Beebeeb account leaves this phone.
    func ownCodeQuestion(_ isPresented: Binding<Bool>, onBackup: @escaping () -> Void, onKeep: @escaping () -> Void,
                         onRemove: @escaping () -> Void) -> some View {
        alert(Text("The code for your Beebeeb account is in here."), isPresented: isPresented) {
            Button("Make a backup file", action: onBackup).accessibilityIdentifier("own-code-backup")
            Button("Keep them", role: .cancel, action: onKeep).accessibilityIdentifier("own-code-keep")
            Button("Remove anyway", role: .destructive, action: onRemove).accessibilityIdentifier("own-code-remove")
        } message: {
            Text("Without it you need your master key (12 words) to sign in again.")
        }
    }
}

extension AppModel {
    /// "24 codes", or what is in the Trash when that is all there is.
    var codesHere: Int { snapshot.items.isEmpty ? snapshot.trash.count : snapshot.items.count }

    /// "Delete 24 codes forever?"
    func askDeleteAll() async -> Bool {
        let count = codesHere
        return await Ask.yes(count == 1 ? String(localized: "Delete 1 code forever?") : String(localized: "Delete \(count) codes forever?"),
                             String(localized: "Without these codes you may not get into those services. Turn off two-factor authentication there first, or keep their backup codes."),
                             button: String(localized: "Delete"), red: true)
    }
}

extension Words {
    /// "just now", then the time as everywhere else.
    static func synced(_ ms: Int64) -> String {
        Date().timeIntervalSince1970 * 1000 - Double(ms) < 90_000 ? String(localized: "just now") : when(ms)
    }

    /// "today, 14:20" at the start of a line.
    static func capital(_ text: String) -> String { text.prefix(1).localizedUppercase + text.dropFirst() }
}
