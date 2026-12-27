import CoreImage
import CoreImage.CIFilterBuiltins
import SwiftUI

/// The QR code and the key; opened by `AppModel.showSetupKey` only.
struct SetupKeyScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    @Environment(\.isSceneCaptured) private var captured
    let id: String

    /// In memory only while this screen is open.
    @State private var shown: ShownKey?
    @State private var error: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: Space.xl) {
                    if let shown {
                        if captured {
                            VStack(spacing: 14) {
                                Image(systemName: "eye.slash").font(.largeTitle).accessibilityHidden(true)
                                Text("Hidden while the screen is recorded or mirrored").multilineTextAlignment(.center)
                            }
                            .font(.body).foregroundStyle(t.textSecondary)
                            .padding(Space.xl).frame(maxWidth: .infinity, minHeight: 280)
                            .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
                            .accessibilityElement(children: .combine)
                            .accessibilityIdentifier("setup-key-hidden")
                        } else {
                            HiddenFromScreenshots { KeyPicture(shown: shown) }
                                .frame(maxWidth: .infinity)
                            SecondButton("Copy key", icon: "doc.on.doc", id: "setup-key-copy") { copy(shown) }
                        }
                    } else if error == nil {
                        ProgressView().frame(maxWidth: .infinity, minHeight: 264)
                    }
                    ErrorLine(text: error)
                    Note("Anyone who sees this can make your codes. Use it to put this code in another app.",
                         tone: .orange, icon: "exclamationmark.triangle")
                        .accessibilityIdentifier("setup-key-note")
                }
                .padding(Space.lg)
            }
            .scrollBounceBehavior(.basedOnSize)
            .background(t.bg)
            .navigationTitle("Setup key")
            .navigationSubtitle(Text(verbatim: app.item(id)?.service ?? ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { SheetCloseItem(id: "setup-key-close") { dismiss() } }
        }
        .task { await load() }
        .onChange(of: phase) { _, phase in if phase == .background { shown = nil; dismiss() } }
        .onDisappear { shown = nil }
    }

    private func load() async {
        let id = id
        do {
            let key = try await app.box.run { try $0.setupKey(id: id) }
            let made = try await VaultBox.away { ShownKey(key: key.key, picture: QrPicture.make(key.link)) }
            if !Task.isCancelled { shown = made }
        } catch let trouble {
            error = Words.text(for: trouble)
        }
    }

    private func copy(_ shown: ShownKey) {
        // Without the spaces: not every app takes them.
        Copy.put(shown.key.filter { !$0.isWhitespace })
        app.say(String(localized: "Copied. The clipboard is emptied in 30 seconds."))
    }
}

private struct ShownKey: @unchecked Sendable {
    /// In groups of four.
    let key: String
    let picture: CGImage?
}

private struct KeyPicture: View {
    @Environment(\.theme) private var t
    let shown: ShownKey

    var body: some View {
        VStack(spacing: Space.lg) {
            if let picture = shown.picture {
                Image(picture, scale: 1, label: Text("QR code with the setup key"))
                    .interpolation(.none).resizable().scaledToFit()
                    .frame(width: 248, height: 248)
                    .padding(Space.lg)
                    // A scanner needs dark on white, also in the dark theme.
                    .background(Color.white, in: RoundedRectangle(cornerRadius: Radius.card))
                    .accessibilityIdentifier("setup-key-qr")
            }
            Text(verbatim: shown.key)
                .font(.title3.monospaced().weight(.medium)).foregroundStyle(t.text)
                .multilineTextAlignment(.center).lineSpacing(4)
                .fixedSize(horizontal: false, vertical: true)
                .speechSpellsOutCharacters()
                .privacySensitive()
                .accessibilityIdentifier("setup-key-text")
        }
    }
}

private enum QrPicture {
    /// One pixel for each block; the screen draws it larger without blurring.
    static func make(_ text: String) -> CGImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let image = filter.outputImage else { return nil }
        return CIContext().createCGImage(image, from: image.extent)
    }
}
