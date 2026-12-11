@preconcurrency import MapLibre
import UIKit

/// Stops a map drawing while its own window scene is in the background. The engine pauses only on application-level
/// notifications, and with CarPlay connected the app stays active while the phone's scene is locked or away.
/// Hiding the view pauses the engine's display link (`-[MLNMapView setHidden:]`).
@MainActor
final class MapScenePause {
    private weak var mapView: MLNMapView?
    private var observers: [NSObjectProtocol] = []

    func install(on mapView: MLNMapView) {
        self.mapView = mapView
        let center = NotificationCenter.default
        observers = [
            center.addObserver(forName: UIScene.didEnterBackgroundNotification, object: nil, queue: .main) { [weak self] note in
                MainActor.assumeIsolated { self?.sceneChanged(note.object, background: true) }
            },
            center.addObserver(forName: UIScene.willEnterForegroundNotification, object: nil, queue: .main) { [weak self] note in
                MainActor.assumeIsolated { self?.sceneChanged(note.object, background: false) }
            },
        ]
    }

    private func sceneChanged(_ scene: Any?, background: Bool) {
        guard let mapView, let own = mapView.window?.windowScene, (scene as AnyObject?) === own, mapView.isHidden != background else { return }
        mapView.isHidden = background
    }

    deinit {
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
    }
}
