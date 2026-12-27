import AVFoundation
import SwiftUI

/// The camera behind the scanner. Starting and stopping block, so they have a queue of their own.
final class ScanCamera: NSObject, AVCaptureMetadataOutputObjectsDelegate, @unchecked Sendable {
    let session = AVCaptureSession()
    /// The texts of the QR codes that are in sight, for every frame that has one.
    @MainActor var onTexts: (([String]) -> Void)?

    private let queue = DispatchQueue(label: "io.beebeeb.twofa.camera", qos: .userInitiated)
    // Only touched on `queue`.
    private var device: AVCaptureDevice?

    /// True when there is a torch.
    func start() async -> Bool {
        await withCheckedContinuation { done in
            queue.async {
                if self.device == nil { self.setUp() }
                if self.device != nil, !self.session.isRunning { self.session.startRunning() }
                done.resume(returning: self.device?.hasTorch ?? false)
            }
        }
    }

    func stop() {
        queue.async { if self.session.isRunning { self.session.stopRunning() } }
    }

    func setTorch(_ on: Bool) {
        queue.async {
            guard let device = self.device, device.hasTorch, device.isTorchAvailable, (try? device.lockForConfiguration()) != nil else { return }
            device.torchMode = on ? .on : .off
            device.unlockForConfiguration()
        }
    }

    private func setUp() {
        // A camera of several lenses changes to the one that focuses close by, which a small QR code needs.
        let found = AVCaptureDevice.DiscoverySession(
            deviceTypes: [.builtInTripleCamera, .builtInDualWideCamera, .builtInWideAngleCamera], mediaType: .video, position: .back).devices.first
        guard let camera = found ?? AVCaptureDevice.default(for: .video), let input = try? AVCaptureDeviceInput(device: camera) else { return }
        let output = AVCaptureMetadataOutput()
        session.beginConfiguration()
        guard session.canAddInput(input), session.canAddOutput(output) else { session.commitConfiguration(); return }
        session.addInput(input)
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        if output.availableMetadataObjectTypes.contains(.qr) { output.metadataObjectTypes = [.qr] }
        session.commitConfiguration()
        // Such a camera starts with its widest lens; this is the picture people know.
        if let zoom = camera.virtualDeviceSwitchOverVideoZoomFactors.first, (try? camera.lockForConfiguration()) != nil {
            camera.videoZoomFactor = min(CGFloat(truncating: zoom), camera.maxAvailableVideoZoomFactor)
            camera.unlockForConfiguration()
        }
        device = camera
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objects: [AVMetadataObject], from connection: AVCaptureConnection) {
        let texts = objects.compactMap { ($0 as? AVMetadataMachineReadableCodeObject)?.stringValue }
        guard !texts.isEmpty else { return }
        MainActor.assumeIsolated { onTexts?(texts) }
    }
}

/// What the camera sees, filling its space.
struct CameraPicture: UIViewRepresentable {
    let session: AVCaptureSession

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var preview: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.preview.videoGravity = .resizeAspectFill
        view.preview.session = session
        return view
    }

    func updateUIView(_ view: PreviewView, context: Context) {}
}
