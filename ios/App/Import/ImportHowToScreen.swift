import SwiftUI

/// The steps for one app.
struct ImportHowToScreen: View {
    @Environment(AppModel.self) private var app
    let source: OtpSource
    let onFile: () -> Void
    @ScaledMetric(relativeTo: .body) private var side: CGFloat = 26

    private var isGoogle: Bool { source == .googleAuthenticator }

    var body: some View {
        PageScroll {
            Card {
                VStack(alignment: .leading, spacing: Space.md) {
                    ForEach(Array(source.steps.enumerated()), id: \.offset) { index, step in
                        if index > 0 { Divider().padding(.leading, side + Space.md) }
                        StepRow(number: source.steps.count > 1 ? index + 1 : nil, text: step)
                    }
                }
            }
            Note(isGoogle ? "These pictures hold your setup keys. Delete them when you're done."
                          : "An export without a password can be read by anyone who finds it. Delete it when you're done.",
                 tone: .orange, icon: "exclamationmark.triangle")
        } bottom: {
            if isGoogle {
                MainButton("Scan the QR codes", id: "import-scan") { app.open(.scan(.googleExport)) }
                SecondButton("From pictures", id: "import-pictures") { app.openPictures() }
            } else {
                MainButton("Choose the file", id: "import-choose", action: onFile)
            }
        }
        .navigationTitle(Text(verbatim: source.title)).navigationBarTitleDisplayMode(.inline)
        .accessibilityElement(children: .contain).accessibilityIdentifier("import-how-to")
    }
}

private struct StepRow: View {
    @Environment(\.theme) private var t
    @ScaledMetric(relativeTo: .body) private var side: CGFloat = 26
    let number: Int?
    let text: LocalizedStringResource

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Space.md) {
            if let number {
                Text(verbatim: "\(number)").font(.footnote.weight(.semibold)).foregroundStyle(t.text)
                    .frame(width: side, height: side).background(t.tile, in: Circle())
            }
            Text(text).font(.body).foregroundStyle(t.text)
                .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
    }
}
