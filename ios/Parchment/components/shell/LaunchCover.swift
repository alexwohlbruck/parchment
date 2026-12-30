import UIKit

/// The launch screen held above the app and its sheets until the map has drawn, then faded away.
@MainActor
enum LaunchCover {
    /// After the map's first frame, how long its tiles get to finish before it shows part-drawn.
    static let tileWait: Duration = .seconds(1)
    /// Lifts the cover even if the map never draws.
    static let hardCap: Duration = .seconds(8)

    private static var window: UIWindow?
    private static var waitingForTiles = false
    private static var afterLift: [() -> Void] = []

    /// Runs `work` once nothing covers the app: now, or as the cover lifts.
    static func whenLifted(_ work: @escaping () -> Void) {
        if window == nil { work() } else { afterLift.append(work) }
    }

    static func install(on scene: UIWindowScene) {
        guard window == nil else { return }
        // Resolved once from the system's appearance, as the launch screen was: the app's own theme may differ.
        let background = UIColor(named: "LaunchBackground")!.resolvedColor(with: scene.traitCollection)
        let root = CoverController(lightStatusBar: scene.traitCollection.userInterfaceStyle == .dark)
        root.view.backgroundColor = background
        let mark = UIImageView(image: UIImage(named: "LaunchMark"))
        mark.translatesAutoresizingMaskIntoConstraints = false
        root.view.addSubview(mark)
        NSLayoutConstraint.activate([
            mark.centerXAnchor.constraint(equalTo: root.view.centerXAnchor),
            mark.centerYAnchor.constraint(equalTo: root.view.centerYAnchor),
        ])
        let window = UIWindow(windowScene: scene)
        window.rootViewController = root
        window.windowLevel = .alert + 2
        window.isHidden = false
        self.window = window
        waitingForTiles = false
        Task {
            try? await Task.sleep(for: hardCap)
            lift()
        }
    }

    /// Lifts once the map is fully drawn, or a moment after its first frame when tiles are slow.
    static func mapDrew(fullyRendered: Bool) {
        guard window != nil else { return }
        if fullyRendered { return lift() }
        guard !waitingForTiles else { return }
        waitingForTiles = true
        Task {
            try? await Task.sleep(for: tileWait)
            lift()
        }
    }

    static func lift() {
        guard let window else { return }
        self.window = nil
        defer {
            afterLift.forEach { $0() }
            afterLift = []
        }
        #if DEBUG
        LaunchTiming.mark("cover lifted")
        #endif
        let mark = window.rootViewController?.view.subviews.first
        let reduceMotion = UIAccessibility.isReduceMotionEnabled
        UIView.animate(withDuration: reduceMotion ? 0.2 : 0.35, delay: 0, options: .curveEaseOut) {
            window.alpha = 0
            if !reduceMotion { mark?.transform = CGAffineTransform(scaleX: 1.15, y: 1.15) }
        } completion: { _ in
            window.isHidden = true
        }
    }
}

private final class CoverController: UIViewController {
    private let lightStatusBar: Bool

    init(lightStatusBar: Bool) {
        self.lightStatusBar = lightStatusBar
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { fatalError() }

    override var preferredStatusBarStyle: UIStatusBarStyle { lightStatusBar ? .lightContent : .darkContent }
}
