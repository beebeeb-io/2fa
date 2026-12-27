import AVFoundation
import SwiftUI

/// The camera, and the parts of a Google export.
struct ScanScreen: View {
    let purpose: ScanPurpose

    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.scenePhase) private var phase
    @Environment(\.openURL) private var openURL
    @Environment(\.dynamicTypeSize) private var typeSize

    @State private var parts = ScanParts.shared
    @State private var access = AVCaptureDevice.authorizationStatus(for: .video)
    @State private var camera: ScanCamera?
    @State private var hasTorch = false
    @State private var torch = false
    @State private var picks = false
    @State private var pictureBusy = false
    /// Why the QR code in sight is not for us.
    @State private var wrong: String?
    @State private var wrongTimer: Task<Void, Never>?
    @State private var feeding = false
    @State private var done = false
    @State private var lastText = ""
    @State private var lastAt = Date.distantPast

    var body: some View {
        ZStack {
            if access == .denied || access == .restricted { noPermission } else { scanner }
        }
        .modifier(PicturePicking(isPresented: $picks, onBusy: { pictureBusy = $0 }) { _ = handle($0, from: .picture) })
        .task { await begin() }
        .onDisappear {
            camera?.stop()
            camera?.onTexts = nil   // it holds this screen, and this screen holds the camera
            camera = nil
            wrongTimer?.cancel()
            parts.forget()
        }
        .onChange(of: phase) { _, phase in
            guard phase == .active else { return }
            torch = false   // iOS turned it off
            access = AVCaptureDevice.authorizationStatus(for: .video)
            // Allowed in Settings meanwhile, or stopped by an error of the system.
            if access == .authorized, !done { Task { await startCamera() } }
        }
        .onChange(of: hint) { _, hint in AccessibilityNotification.Announcement(hint).post() }
    }

    // MARK: the camera

    private var scanner: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let camera {
                CameraPicture(session: camera.session).ignoresSafeArea()
                    .accessibilityElement().accessibilityLabel(Text("Camera")).accessibilityIdentifier("scan-camera")
            }
            ScrollView {
                VStack(spacing: Space.lg) {
                    Text(verbatim: hint).font(.body).foregroundStyle(.white).multilineTextAlignment(.center)
                        .padding(.horizontal, Space.lg).padding(.vertical, Space.md)
                        .background(.black.opacity(0.65), in: RoundedRectangle(cornerRadius: Radius.pill))
                        .accessibilityIdentifier("scan-hint")
                    ScanFrame().stroke(.white, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                        .frame(width: 260, height: 260).accessibilityHidden(true)
                    if parts.total > 1, parts.total <= 12 { dots }
                }
                .padding(Space.lg).frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
            .defaultScrollAnchor(.center, for: .alignment)
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            HStack {
                roundButton("xmark", label: "Close", id: "scan-close") { app.cover = nil }
                Spacer()
                if hasTorch {
                    roundButton(torch ? "flashlight.on.fill" : "flashlight.off.fill", label: "Torch", on: torch, id: "scan-torch") {
                        torch.toggle()
                        camera?.setTorch(torch)
                    }
                    .accessibilityValue(torch ? Text("On") : Text("Off"))
                }
            }
            .padding(.horizontal, Space.lg).padding(.top, Space.sm)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            AdaptiveStack(spacing: Space.sm) {
                if collects {
                    darkButton("From pictures", icon: "photo", id: "scan-picture") { picks = true }
                } else {
                    darkButton("From a picture", icon: "photo", id: "scan-picture") { picks = true }
                    darkButton("Enter a setup key", icon: "key", id: "scan-enter-key") { app.open(.enterKey) }
                }
            }
            .padding(.horizontal, Space.lg).padding(.vertical, Space.sm)
        }
    }

    /// An export of several QR codes: asked for, or found while scanning.
    private var collects: Bool { purpose == .googleExport || parts.total > 0 }

    private var hint: String {
        if let wrong { return wrong }
        if parts.total > 0 {
            return parts.startedAgain ? String(localized: "This is a new export. Scan all its QR codes.")
                                      : String(localized: "\(parts.have) of \(parts.total) scanned. Show the next QR code.")
        }
        return purpose == .googleExport ? String(localized: "Scan the QR codes") : String(localized: "Point at the QR code of the service")
    }

    private var dots: some View {
        HStack(spacing: Space.md) {
            ForEach(0..<parts.total, id: \.self) { place in
                Circle().fill(place < parts.have ? Color.white : Color.clear)
                    .overlay(Circle().strokeBorder(.white, lineWidth: 2))
                    .frame(width: 12, height: 12)
            }
        }
        .padding(Space.sm).background(.black.opacity(0.65), in: Capsule())
        .accessibilityHidden(true)
    }

    private func roundButton(_ icon: String, label: LocalizedStringResource, on: Bool = false, id: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 18, weight: .medium)).foregroundStyle(on ? Color.black : Color.white)
                .frame(width: 44, height: 44)
                .background(on ? Color.white : Color.black.opacity(0.65), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(Text(label)).accessibilityIdentifier(id)
    }

    private func darkButton(_ title: LocalizedStringResource, icon: String, id: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: Space.sm) {
                Image(systemName: icon).accessibilityHidden(true)
                Text(title).multilineTextAlignment(.center)
            }
            .font(.subheadline.weight(.semibold)).foregroundStyle(.white)
            .padding(.horizontal, Space.sm).padding(.vertical, Space.sm)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(.black.opacity(0.65), in: RoundedRectangle(cornerRadius: Radius.button))
            .contentShape(RoundedRectangle(cornerRadius: Radius.button))
        }
        .buttonStyle(PressStyle()).accessibilityIdentifier(id)
    }

    // MARK: without the camera

    private var noPermission: some View {
        ScrollView {
            VStack(spacing: Space.xl) {
                PageMessage(icon: Image(systemName: "camera"), title: "Beebeeb 2FA needs the camera to scan",
                            text: "The picture is read on this phone and not kept.") {
                    // Parts of an export can come in as pictures and links too.
                    if parts.total > 0 { Note("\(hint)").accessibilityIdentifier("scan-hint") }
                }
                if typeSize.isAccessibilitySize { permissionButtons.padding(.horizontal, Space.lg) }
            }
            .padding(.top, 120).padding(.bottom, Space.lg)
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if !typeSize.isAccessibilitySize {
                permissionButtons.padding(.horizontal, Space.lg).padding(.vertical, Space.sm)
                    .frame(maxWidth: .infinity).background(Color(.systemBackground))
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            HStack {
                Button { app.cover = nil } label: {
                    Image(systemName: "xmark").font(.system(size: 18, weight: .medium)).foregroundStyle(t.text)
                        .frame(width: 44, height: 44).glassEffect(.regular, in: Circle()).contentShape(Circle())
                }
                .buttonStyle(PressStyle()).accessibilityLabel(Text("Close")).accessibilityIdentifier("scan-close")
                Spacer()
            }
            .padding(.horizontal, Space.lg).padding(.top, Space.sm)
        }
        .background(Color(.systemBackground).ignoresSafeArea())
    }

    private var permissionButtons: some View {
        VStack(spacing: Space.sm) {
            MainButton("Open Settings", id: "scan-settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
            }
            if collects {
                SecondButton("From pictures", id: "scan-picture") { picks = true }
            } else {
                SecondButton("Enter a setup key", id: "scan-enter-key") { app.open(.enterKey) }
            }
        }
    }

    // MARK: work

    private func begin() async {
        if access == .notDetermined {
            _ = await AVCaptureDevice.requestAccess(for: .video)
            access = AVCaptureDevice.authorizationStatus(for: .video)
        }
        if access == .authorized { await startCamera() }
    }

    private func startCamera() async {
        if let camera {
            hasTorch = await camera.start()
            return
        }
        let new = ScanCamera()
        new.onTexts = { found($0) }
        camera = new
        hasTorch = await new.start()
        // The scanner closed while iOS was asking for the camera.
        if Task.isCancelled {
            new.stop()
            new.onTexts = nil
            camera = nil
        }
    }

    private var pauses: Bool { done || picks || pictureBusy || app.account.isLocked }

    private func found(_ texts: [String]) {
        guard !pauses, !feeding else { return }
        // The same code stays in sight for many frames.
        let fresh = texts.filter { $0 != lastText || Date().timeIntervalSince(lastAt) > 1 }
        guard let last = fresh.last else { return }
        lastText = last
        lastAt = Date()
        feeding = true
        Task {
            defer { feeding = false }
            for text in fresh {
                guard let result = await parts.feed(text), !pauses else { continue }
                if handle(result, from: .scan) { return }
            }
        }
    }

    /// True when the scanner is ready with it.
    private func handle(_ result: OtpScanResult, from origin: NewCode.Origin) -> Bool {
        switch result {
        case .code, .import:
            done = true
            camera?.stop()
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            app.take(result, from: origin)
            return true
        case .part:
            wrong = nil
            UINotificationFeedbackGenerator().notificationOccurred(.success)
        case .seen:
            wrong = nil
        case .notACode(let reason):
            wrong = Words.text(for: reason)
            wrongTimer?.cancel()
            wrongTimer = Task {
                try? await Task.sleep(for: .seconds(3))
                if !Task.isCancelled { wrong = nil }
            }
        }
        return false
    }
}

/// The four corners around the place for the QR code.
private struct ScanFrame: Shape {
    func path(in rect: CGRect) -> Path {
        let radius: CGFloat = 18, arm: CGFloat = 40
        var path = Path()
        // Each corner, and which way its arms point.
        let corners: [(CGPoint, CGFloat, CGFloat)] = [
            (CGPoint(x: rect.minX, y: rect.minY), 1, 1), (CGPoint(x: rect.maxX, y: rect.minY), -1, 1),
            (CGPoint(x: rect.maxX, y: rect.maxY), -1, -1), (CGPoint(x: rect.minX, y: rect.maxY), 1, -1),
        ]
        for (corner, x, y) in corners {
            path.move(to: CGPoint(x: corner.x, y: corner.y + arm * y))
            path.addLine(to: CGPoint(x: corner.x, y: corner.y + radius * y))
            path.addQuadCurve(to: CGPoint(x: corner.x + radius * x, y: corner.y), control: corner)
            path.addLine(to: CGPoint(x: corner.x + arm * x, y: corner.y))
        }
        return path
    }
}
