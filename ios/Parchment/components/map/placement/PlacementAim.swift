@preconcurrency import MapLibre
import UIKit

/// A placing surface's hold on the map: follows the input that touches it (`PlacementMode.for`) and, while touch is
/// placing, aims the crosshair at the middle of the map the sheets leave.
@MainActor
final class PlacementAim {
    private let crosshair = PlacementCrosshairView()
    private let inputs = PlacementInputRecognizer()
    private weak var mapView: MLNMapView?

    /// Adds the crosshair over what is already on the map; `onMode` hears each gesture's input.
    func install(on mapView: MLNMapView, onMode: @escaping (PlacementMode) -> Void) {
        self.mapView = mapView
        crosshair.frame = mapView.bounds
        crosshair.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        mapView.addSubview(crosshair)
        inputs.onInput = { input in onMode(PlacementMode.for(input, media: .init(anyFine: true, primaryCoarse: false))) }
        mapView.addGestureRecognizer(inputs)
    }

    /// Shows the crosshair while `placing` and enough map shows to aim at, and returns its screen point and the
    /// `[lng, lat]` under it. `bottomCover` is what sits over the map above the sheet, such as a toolbar.
    @discardableResult
    func aim(_ placing: Bool, bottomCover: CGFloat = 0) -> (point: CGPoint, position: [Double])? {
        let map = MapStore.shared
        guard let mapView, placing, !map.isMapMostlyHidden else {
            crosshair.show(at: nil)
            return nil
        }
        var visible = map.visibleArea
        visible.size.height = max(visible.height - bottomCover, 0)
        let point = PlacementMode.crosshairPoint(in: visible)
        crosshair.show(at: point)
        let c = mapView.convert(point, toCoordinateFrom: mapView)
        return (point, [c.longitude, c.latitude])
    }
}
