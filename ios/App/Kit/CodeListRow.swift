import SwiftUI

/// A code in the list and in search: names above the digits, and the time left at the height of the digits. The line under the digits
/// keeps its place when it is empty, so that no row moves in the last seconds. One element for VoiceOver.
struct CodeListRow: View {
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var typeSize
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    let item: OtpItem
    let face: CodeFace
    /// While selecting, the end of the row belongs to the handle.
    var editing = false
    /// A tap by VoiceOver.
    let onActivate: () -> Void
    /// A counter code: always a new one.
    var onRefresh: (() -> Void)? = nil

    var body: some View {
        let large = typeSize.isAccessibilitySize
        Group {
            if large {
                VStack(alignment: .leading, spacing: Space.sm) {
                    LetterTile(letter: item.letter, tone: item.tone)
                    names
                    CodeDigits(face)
                    line
                    trailing
                }
            } else {
                HStack(alignment: .top, spacing: Space.md) {
                    LetterTile(letter: item.letter, tone: item.tone)
                    VStack(alignment: .leading, spacing: 2) {
                        names
                        HStack(spacing: Space.sm) {
                            CodeDigits(face).frame(minHeight: 36)
                            Spacer(minLength: Space.sm)
                            trailing
                        }
                        line
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .alignmentGuide(.listRowSeparatorLeading) { _ in large ? 0 : 40 * min(scale, 1.6) + Space.md }
        .contentShape(Rectangle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: spoken))
        // Read out on arrival and when asked again. Without the trait for frequent updates it is not repeated every second.
        .accessibilityValue(face.seconds.map { Text("\($0) seconds left") } ?? Text(verbatim: ""))
        .accessibilityHint(hint)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { onActivate() }
        .accessibilityActions {
            if let onRefresh, !editing { Button("New code", action: onRefresh) }
        }
        .accessibilityIdentifier("code-row")
    }

    @ViewBuilder private var names: some View {
        Text(verbatim: item.service).font(.body).foregroundStyle(t.text).fitLines()
        if !item.account.isEmpty {
            Text(verbatim: item.account).font(.subheadline).foregroundStyle(t.textSecondary).fitLines()
        }
    }

    private var line: some View {
        Group {
            if let next = face.next {
                Text("Next \(next)")
            } else if let used = face.used {
                Text("Used code \(String(used))")
            } else {
                Text(verbatim: " ")
            }
        }
        .font(.footnote).monospacedDigit().foregroundStyle(t.textSecondary)
        .privacySensitive(face.next != nil)
    }

    @ViewBuilder private var trailing: some View {
        if editing {
            EmptyView()
        } else if let seconds = face.seconds {
            HStack(spacing: Space.sm) {
                if face.copied {
                    Text("Copied").font(.subheadline.weight(.medium)).foregroundStyle(t.text)
                } else {
                    Text(verbatim: "\(seconds)").font(.subheadline).monospacedDigit()
                        .foregroundStyle(face.last ? t.redText : t.textSecondary)
                }
                TimeRing(seconds: seconds, fraction: face.fraction, last: face.last, showsSeconds: false)
            }
            .fixedSize()
        } else if let onRefresh {
            Button(action: onRefresh) {
                Image(systemName: "arrow.clockwise").font(.body.weight(.medium)).foregroundStyle(t.textSecondary)
                    .frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .buttonStyle(.borderless).padding(-10)
            .accessibilityIdentifier("code-refresh")
        }
    }

    private var hint: Text {
        if editing { return Text(verbatim: "") }
        switch face.look {
        case .digits: return Text("Copies the code")
        case .hidden: return Text("Shows and copies the code")
        case .notMade: return Text("Makes and copies a new code")
        }
    }

    /// Service, account and the digits one by one.
    private var spoken: String {
        var parts = [item.service, item.account].filter { !$0.isEmpty }
        switch face.look {
        case .digits(let text): parts.append(CodeSpeech.digits(text))
        case .hidden: parts.append(String(localized: "Code hidden"))
        case .notMade: break
        }
        return parts.joined(separator: ", ")
    }
}
