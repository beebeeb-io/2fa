import CoreImage
import PhotosUI
import SwiftUI
import Vision

/// The system's picture picker, reading the QR codes in what was chosen, and the message when there is none for us. Attached once, in
/// `RootView`; `AppModel.openPictures()` opens it.
struct PictureFlow: ViewModifier {
    @Environment(AppModel.self) private var app
    @Binding var isPresented: Bool

    func body(content: Content) -> some View {
        content.modifier(PicturePicking(isPresented: $isPresented) { result in
            Task {
                // A picture can take a while to arrive, and something else may be open by now.
                guard await app.mayCloseSheet() else { return }
                switch result {
                case .part, .seen: app.openWhenAccountCloses { app.open(.scan(.googleExport)) }   // the scanner collects the other parts
                default: app.take(result, from: .picture)
                }
            }
        })
    }
}

/// Picking pictures and reading them, for the menu and for the scanner. `onResult` never gets `.notACode`: that is told here.
struct PicturePicking: ViewModifier {
    private enum Problem {
        case nothingFound
        case notForUs(String)

        var title: String {
            switch self {
            case .nothingFound: String(localized: "No QR code found")
            case .notForUs(let text): text
            }
        }
    }

    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Binding var isPresented: Bool
    /// True while a picture is read or a message is open.
    var onBusy: (Bool) -> Void = { _ in }
    let onResult: (OtpScanResult) -> Void

    @State private var picked: [PhotosPickerItem] = []
    @State private var reading = false
    @State private var problem: Problem?
    @State private var showsProblem = false

    init(isPresented: Binding<Bool>, onBusy: @escaping (Bool) -> Void = { _ in }, onResult: @escaping (OtpScanResult) -> Void) {
        _isPresented = isPresented
        self.onBusy = onBusy
        self.onResult = onResult
    }

    func body(content: Content) -> some View {
        content
            .photosPicker(isPresented: $isPresented, selection: $picked, maxSelectionCount: 40, selectionBehavior: .ordered, matching: .images)
            .onChange(of: picked) { _, items in
                guard !items.isEmpty else { return }
                picked = []
                Task { await read(items) }
            }
            .onChange(of: reading || showsProblem) { _, busy in onBusy(busy) }
            .overlay {
                if reading {
                    ProgressView().controlSize(.large).tint(t.text)
                        .padding(Space.xl)
                        .background(t.card, in: RoundedRectangle(cornerRadius: Radius.card))
                        .accessibilityLabel(Text("Reading the picture…"))
                        .accessibilityIdentifier("picture-reading")
                }
            }
            .alert(problem?.title ?? "", isPresented: $showsProblem, presenting: problem) { problem in
                switch problem {
                case .nothingFound:
                    Button("From a picture") { later { isPresented = true } }.accessibilityIdentifier("picture-again")
                    Button("Enter a setup key") { later { app.open(.enterKey) } }.accessibilityIdentifier("picture-enter-key")
                    Button("Cancel", role: .cancel) {}.accessibilityIdentifier("picture-cancel")
                case .notForUs:
                    Button("OK", role: .cancel) {}.accessibilityIdentifier("picture-ok")
                }
            } message: { problem in
                if case .nothingFound = problem { Text("Choose a sharper picture, or enter the setup key.") }
            }
    }

    private func read(_ items: [PhotosPickerItem]) async {
        reading = true
        let start = ContinuousClock.now
        var texts: [String] = []
        var unread = 0, notLoaded = 0
        for item in items {
            guard let picture = try? await item.loadTransferable(type: Data.self) else { notLoaded += 1; continue }
            let found = await PictureReader.texts(in: picture)
            if found.isEmpty { unread += 1 }
            texts += found
        }
        // The picker must be gone before anything else can open.
        try? await Task.sleep(until: start + .milliseconds(700), clock: .continuous)
        // Everything in one go: several codes become a small import, and the parts of an export come together.
        let result = texts.isEmpty ? nil : await ScanParts.shared.feed(texts.joined(separator: "\n"))
        reading = false
        switch result {
        case nil where notLoaded == items.count: tell(.notForUs(Words.tryAgain))
        case nil: tell(.nothingFound)
        case .notACode(let reason)?: tell(.notForUs(Words.text(for: reason)))
        case let result?:
            onResult(result)
            // Somebody deletes the pictures after this: a code that is not in must not go unnoticed.
            let missing = unread + notLoaded
            if missing > 0 { app.sayFailed(String(localized: "No QR code found in \(missing) of the pictures.")) }
        }
    }

    private func tell(_ new: Problem) {
        problem = new
        showsProblem = true
    }

    /// After the message is gone.
    private func later(_ work: @escaping @MainActor () -> Void) {
        Task {
            try? await Task.sleep(for: .milliseconds(400))
            work()
        }
    }
}

/// Finds the text of every QR code in a picture. Nothing of the picture is kept.
enum PictureReader {
    static func texts(in picture: Data) async -> [String] {
        (try? await VaultBox.away { read(picture) }) ?? []
    }

    private static func read(_ picture: Data) -> [String] {
        let request = VNDetectBarcodesRequest()
        request.symbologies = [.qr]
        try? VNImageRequestHandler(data: picture, options: [:]).perform([request])
        let found = (request.results ?? []).compactMap(\.payloadStringValue)
        if !found.isEmpty { return found }
        // The older detector sometimes reads what Vision misses.
        guard let image = CIImage(data: picture),
              let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyHigh])
        else { return [] }
        return detector.features(in: image).compactMap { ($0 as? CIQRCodeFeature)?.messageString }
    }
}
