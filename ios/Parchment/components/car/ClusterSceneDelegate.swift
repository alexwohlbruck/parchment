import CarPlay
import UIKit

/// The instrument cluster (14h-c): a map-only window following the puck, zoomed by the car's own controls. The next
/// maneuver and lanes reach the cluster as `CarGuidance`'s navigation metadata, not drawn here.
final class ClusterSceneDelegate: UIResponder, CPTemplateApplicationInstrumentClusterSceneDelegate, CPInstrumentClusterControllerDelegate {
    private var map: CarMapController?
    private var dark = true

    func templateApplicationInstrumentClusterScene(_ scene: CPTemplateApplicationInstrumentClusterScene,
                                                   didConnect instrumentClusterController: CPInstrumentClusterController) {
        dark = scene.contentStyle != .light
        instrumentClusterController.delegate = self
    }

    func templateApplicationInstrumentClusterScene(_ scene: CPTemplateApplicationInstrumentClusterScene,
                                                   didDisconnect instrumentClusterController: CPInstrumentClusterController) {
        release()
    }

    func contentStyleDidChange(_ contentStyle: UIUserInterfaceStyle) {
        dark = contentStyle != .light
        map?.setDark(dark)
    }

    func instrumentClusterControllerDidConnect(_ instrumentClusterWindow: UIWindow) {
        let map = CarMapController(dark: dark, role: .cluster)
        instrumentClusterWindow.rootViewController = map
        self.map = map
    }

    func instrumentClusterControllerDidDisconnectWindow(_ instrumentClusterWindow: UIWindow) {
        release()
        instrumentClusterWindow.rootViewController = nil
    }

    func instrumentClusterControllerDidZoom(in instrumentClusterController: CPInstrumentClusterController) {
        map?.zoom(by: 1)
    }

    func instrumentClusterControllerDidZoomOut(_ instrumentClusterController: CPInstrumentClusterController) {
        map?.zoom(by: -1)
    }

    private func release() {
        map?.tearDown()
        map = nil
    }
}
