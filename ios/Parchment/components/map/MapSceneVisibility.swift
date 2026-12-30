import UIKit

/// An app-wide foreground event can be for CarPlay while the phone is still locked.
/// Reconcile after the renderer handles that event, and pause synchronously when our scene leaves.
@MainActor
final class MapSceneVisibility {
    private let center: NotificationCenter
    private let scene: () -> (owner: NSObject?, foreground: Bool)
    private let appBackground: () -> Bool
    private let display: (Bool) -> Void
    private var observers: [NSObjectProtocol] = []

    init(center: NotificationCenter = .default, scene: @escaping () -> (owner: NSObject?, foreground: Bool),
         appBackground: @escaping () -> Bool = { UIApplication.shared.applicationState == .background },
         display: @escaping (Bool) -> Void) {
        self.center = center
        self.scene = scene
        self.appBackground = appBackground
        self.display = display
        for name in [UIScene.didEnterBackgroundNotification, UIScene.willEnterForegroundNotification, UIScene.didActivateNotification] {
            observers.append(center.addObserver(forName: name, object: nil, queue: .main) { [weak self] note in
                guard let sender = note.object as AnyObject? else { return }
                let senderID = ObjectIdentifier(sender)
                MainActor.assumeIsolated {
                    guard let self, let own = self.scene().owner, senderID == ObjectIdentifier(own) else { return }
                    self.display(name != UIScene.didEnterBackgroundNotification && !self.appBackground())
                }
            })
        }
        observers.append(center.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main) { [weak self] _ in
            DispatchQueue.main.async { [weak self] in self?.reconcile() }
        })
        observers.append(center.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.reconcile() }
        })
    }

    func reconcile() {
        let current = scene()
        display(current.owner != nil && current.foreground && !appBackground())
    }

    isolated deinit {
        observers.forEach(center.removeObserver)
    }
}
