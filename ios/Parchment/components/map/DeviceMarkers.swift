@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// `device-locations-layer.ts` as annotation views: the user's other devices as disc plates with the device glyph,
/// with the Friends layer, while the Devices tab is open, or for the device whose page is open; never under guidance or a
/// collection.
@MainActor
final class DeviceMarkers {
    private weak var mapView: MLNMapView?
    private var annotations: [String: DeviceAnnotation] = [:]

    func attach(to mapView: MLNMapView) {
        guard self.mapView !== mapView else { return }
        self.mapView = mapView
        observe()
    }

    func view(for annotation: MLNAnnotation) -> MLNAnnotationView? {
        guard let annotation = annotation as? DeviceAnnotation else { return nil }
        let view = DeviceMarkerView(annotation: annotation)
        view.show(annotation.marker, fresh: annotation.fresh)
        return view
    }

    func tap(at point: CGPoint) -> Bool {
        guard let mapView else { return false }
        for annotation in annotations.values {
            guard let view = mapView.view(for: annotation), !view.isHidden,
                  view.frame.insetBy(dx: -8, dy: -8).contains(point) else { continue }
            Router.shared.push(.deviceDetail(id: annotation.marker.id))
            return true
        }
        return false
    }

    private func observe() {
        let (markers, now) = withObservationTracking {
            let store = DevicesStore.shared
            let showAll = store.listOpen || (LayersStore.shared.isFriendsLayerVisible && FriendsStore.shared.canReadSocial)
            let markers = PersonalMarkers.areHidden ? [] : Devices.markers(store.devices, showAll: showAll, openDeviceId: store.openDeviceId)
            return (markers, LocationSharingStore.shared.tick)
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        apply(markers, now: now)
    }

    private func apply(_ markers: [DeviceMarker], now: Date) {
        guard let mapView else { return }
        let keep = Set(markers.map(\.id))
        for (id, annotation) in annotations where !keep.contains(id) {
            mapView.removeAnnotation(annotation)
            annotations[id] = nil
        }
        for marker in markers {
            let fresh = Devices.isFresh(reportedAt: marker.updatedAt, now: now)
            let coordinate = CLLocationCoordinate2D(latitude: marker.coordinates.lat, longitude: marker.coordinates.lng)
            if let annotation = annotations[marker.id] {
                guard annotation.marker != marker || annotation.fresh != fresh else { continue }
                annotation.marker = marker
                annotation.fresh = fresh
                annotation.coordinate = coordinate
                (mapView.view(for: annotation) as? DeviceMarkerView)?.show(marker, fresh: fresh)
            } else {
                let annotation = DeviceAnnotation(marker: marker, fresh: fresh)
                annotation.coordinate = coordinate
                annotations[marker.id] = annotation
                mapView.addAnnotation(annotation)
            }
        }
    }
}

nonisolated final class DeviceAnnotation: MLNPointAnnotation, @unchecked Sendable {
    var marker: DeviceMarker
    var fresh: Bool

    init(marker: DeviceMarker, fresh: Bool) {
        self.marker = marker
        self.fresh = fresh
        super.init()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }
}

/// `DeviceMarker.vue`: a 28 pt accent disc with the device glyph and no pulse, in the default paint at 80 % once stale.
final class DeviceMarkerView: MLNAnnotationView {
    private static let size: CGFloat = 28

    private let plate = UIView()
    private let glyph = UIImageView()

    init(annotation: DeviceAnnotation) {
        super.init(annotation: annotation, reuseIdentifier: nil)
        let side = Self.size
        frame = CGRect(x: 0, y: 0, width: side, height: side)
        isUserInteractionEnabled = false
        isAccessibilityElement = true
        accessibilityTraits = .button
        plate.frame = bounds
        plate.layer.cornerRadius = side / 2
        plate.layer.borderWidth = 2
        plate.layer.borderColor = UIColor.white.cgColor
        layer.shadowColor = UIColor.black.cgColor
        layer.shadowOpacity = 0.25
        layer.shadowRadius = 3
        layer.shadowOffset = CGSize(width: 0, height: 1)
        glyph.frame = plate.bounds.insetBy(dx: 6, dy: 6)
        glyph.contentMode = .scaleAspectFit
        glyph.tintColor = .white
        glyph.preferredSymbolConfiguration = UIImage.SymbolConfiguration(pointSize: 13, weight: .semibold)
        plate.addSubview(glyph)
        addSubview(plate)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    func show(_ marker: DeviceMarker, fresh: Bool) {
        glyph.image = UIImage(systemName: marker.formFactor == .tablet ? "ipad" : "iphone")
        plate.backgroundColor = fresh ? Theme.primaryUIColor : .systemGray
        alpha = fresh ? 1 : 0.8
        accessibilityLabel = marker.name
        accessibilityValue = t(fresh ? "general.updated" : "general.lastSeen") + " " + TimeAgo.format(marker.updatedAt)
    }
}
