@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// `CentrePinStore`'s pin over the map: the selected-place teardrop, fixed where a framed point lands, with the
/// coordinate under its tip reported back after each camera move.
@MainActor
final class CentrePin {
    private static let tipInset: CGFloat = 41 - 34.8

    private weak var mapView: MLNMapView?
    private let pin = UIImageView()
    private let store: CentrePinStore
    private let map: MapStore

    init(store: CentrePinStore, map: MapStore) {
        self.store = store
        self.map = map
        pin.isUserInteractionEnabled = false
        pin.isHidden = true
        pin.layer.shadowColor = UIColor.black.cgColor
        pin.layer.shadowOpacity = 0.25
        pin.layer.shadowRadius = 2
        pin.layer.shadowOffset = CGSize(width: 0, height: 1)
    }

    func install(on mapView: MLNMapView) {
        self.mapView = mapView
        mapView.addSubview(pin)
        observe()
    }

    func cameraDidChange() {
        guard let mapView, store.owner != nil else { return }
        let tip = tipPoint(in: mapView)
        let c = mapView.convert(tip, toCoordinateFrom: mapView)
        store.point = Coordinates(lat: c.latitude, lng: c.longitude)
    }

    private func observe() {
        let shown = withObservationTracking {
            _ = map.screenHeight
            _ = map.floatingBottomCover
            return store.owner != nil
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        layout(shown: shown)
    }

    private func layout(shown: Bool) {
        guard let mapView else { return }
        pin.isHidden = !shown
        guard shown else { return }
        if pin.image == nil, let image = mapView.style?.image(forName: SelectedPlaceLayers.pinImage) {
            pin.image = image
            pin.sizeToFit()
        }
        let tip = tipPoint(in: mapView)
        let size = pin.bounds.size
        pin.frame.origin = CGPoint(x: tip.x - size.width / 2, y: tip.y - size.height + Self.tipInset)
        mapView.bringSubviewToFront(pin)
    }

    /// Where `MapStore.frame(.fly)` puts a point: the middle of the map above the framing cover.
    private func tipPoint(in mapView: MLNMapView) -> CGPoint {
        let size = mapView.bounds.size
        let top = mapView.safeAreaInsets.top
        let leading = map.leadingCover
        let height = max(size.height - top - map.framingCover, 0)
        return CGPoint(x: leading + (size.width - leading) / 2, y: top + height / 2)
    }
}
