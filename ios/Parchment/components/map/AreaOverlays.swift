@preconcurrency import MapLibre
import UIKit

/// The shaded areas features draw over the map from their own stores: the saved offline areas, and Ask's
/// travel-time area.
@MainActor
final class AreaOverlays {
    let offlineRegions = OfflineRegionLayers()
    let askReach = AskReachLayers()

    func attach(to style: MLNStyle, mapView: MLNMapView) {
        askReach.attach(to: style, mapView: mapView)
        offlineRegions.attach(to: style, mapView: mapView)
    }

    /// A tap on a saved area opens it; false when there's none under the point.
    func tap(at point: CGPoint, hitSize: CGFloat) -> Bool {
        guard let id = offlineRegions.area(at: point, hitSize: hitSize) else { return false }
        Router.shared.push(.offlineMapsEdit(id: id))
        return true
    }
}
