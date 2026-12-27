import SwiftUI
import UIKit

/// The ground colour with the mark, in a window above every sheet, as soon as the app is not active (`RootView` knows the exceptions).
/// The app switcher then never holds a code or a key.
@MainActor
enum PrivacyCover {
    private static var windows: [UIWindow] = []

    static func set(_ on: Bool) {
        guard on else {
            windows.forEach { $0.isHidden = true }
            windows.removeAll()
            return
        }
        guard windows.isEmpty else { return }
        for scene in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }) {
            let window = UIWindow(windowScene: scene)
            window.windowLevel = .alert + 1
            window.rootViewController = UIHostingController(rootView: Themed { CoverView() })
            window.isHidden = false   // visible without becoming key: the keyboard stays where it is
            windows.append(window)
        }
    }

    private struct CoverView: View {
        @Environment(\.theme) private var t
        var body: some View {
            ZStack {
                t.bg.ignoresSafeArea()
                Image("AppSymbol").resizable().scaledToFit().frame(width: 72, height: 72).foregroundStyle(t.text)
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: "Beebeeb 2FA"))
            .accessibilityIdentifier("privacy-cover")
        }
    }
}

/// The icon of the app, with its round corners.
struct AppMark: View {
    var size: CGFloat = 56
    var body: some View {
        Image("AppMark").resizable().interpolation(.high).scaledToFit()
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.22, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// Keeps its content out of screenshots, screen recordings and a mirrored screen. iOS has no public call for it: the content is drawn
/// inside the layer a secure text field keeps for its dots. Only for a screen that shows a setup key.
struct HiddenFromScreenshots<Content: View>: UIViewControllerRepresentable {
    @ViewBuilder var content: () -> Content

    func makeUIViewController(context: Context) -> SecureCanvasHost { SecureCanvasHost(root(context)) }
    func updateUIViewController(_ controller: SecureCanvasHost, context: Context) { controller.host.rootView = root(context) }

    func sizeThatFits(_ proposal: ProposedViewSize, uiViewController: SecureCanvasHost, context: Context) -> CGSize? {
        uiViewController.host.sizeThatFits(in: CGSize(width: proposal.width ?? .greatestFiniteMagnitude,
                                                      height: proposal.height ?? .greatestFiniteMagnitude))
    }

    /// A key that was on screen does not stay behind in a view that is gone.
    static func dismantleUIViewController(_ controller: SecureCanvasHost, coordinator: ()) { controller.host.rootView = AnyView(EmptyView()) }

    /// A hosting controller of its own starts with an empty environment: hand ours on.
    private func root(_ context: Context) -> AnyView { AnyView(content().environment(\.self, context.environment)) }
}

final class SecureCanvasHost: UIViewController {
    let host: UIHostingController<AnyView>
    /// Kept alive: the protection belongs to its canvas.
    private let field = UITextField()

    init(_ root: AnyView) {
        host = UIHostingController(rootView: root)
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable) required init?(coder: NSCoder) { fatalError("no storyboard") }

    override func loadView() {
        field.isSecureTextEntry = true
        field.layoutIfNeeded()
        // By name, never by place. Without it (a later iOS) the content is shown as usual.
        let canvas = field.subviews.first { String(describing: type(of: $0)).contains("CanvasView") }
        canvas?.subviews.forEach { $0.removeFromSuperview() }
        canvas?.isUserInteractionEnabled = true
        view = canvas ?? UIView()
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        host.safeAreaRegions = []
        host.view.backgroundColor = .clear
        addChild(host)
        host.view.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(host.view)
        NSLayoutConstraint.activate([
            host.view.topAnchor.constraint(equalTo: view.topAnchor), host.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            host.view.leadingAnchor.constraint(equalTo: view.leadingAnchor), host.view.trailingAnchor.constraint(equalTo: view.trailingAnchor),
        ])
        host.didMove(toParent: self)
    }
}
