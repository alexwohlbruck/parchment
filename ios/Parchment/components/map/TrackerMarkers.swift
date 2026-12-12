@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// `tracker-locations-layer.ts` as annotation views: a disc plate with the vehicle's glyph for each active vehicle with a
/// location, while the Trackers layer is on and no guidance is drawing the traveller's own puck. Nothing moves, so a view changes only when its vehicle does.
@MainActor
final class TrackerMarkers {
    private weak var mapView: MLNMapView?
    private var annotations: [String: TrackerAnnotation] = [:]

    func attach(to mapView: MLNMapView) {
        guard self.mapView !== mapView else { return }
        self.mapView = mapView
        observe()
    }

    func view(for annotation: MLNAnnotation) -> MLNAnnotationView? {
        guard let annotation = annotation as? TrackerAnnotation else { return nil }
        let view = TrackerMarkerView(annotation: annotation)
        view.show(annotation.vehicle)
        return view
    }

    func tap(at point: CGPoint) -> Bool {
        guard let mapView else { return false }
        for annotation in annotations.values {
            guard let view = mapView.view(for: annotation), view.frame.insetBy(dx: -8, dy: -8).contains(point) else { continue }
            Router.shared.push(.trackerDetail(id: annotation.vehicle.id))
            return true
        }
        return false
    }

    private func observe() {
        let vehicles = withObservationTracking {
            LayersStore.shared.isTrackersLayerVisible && !GuidanceStore.shared.isActive ? VehiclesStore.shared.activeVehicles.filter { $0.lastKnownLocation != nil } : []
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        apply(vehicles)
    }

    private func apply(_ vehicles: [UserVehicle]) {
        guard let mapView else { return }
        let keep = Set(vehicles.map(\.id))
        for (id, annotation) in annotations where !keep.contains(id) {
            mapView.removeAnnotation(annotation)
            annotations[id] = nil
        }
        for vehicle in vehicles {
            guard let point = vehicle.lastKnownLocation else { continue }
            let coordinate = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
            if let annotation = annotations[vehicle.id] {
                guard annotation.vehicle != vehicle else { continue }
                annotation.vehicle = vehicle
                annotation.coordinate = coordinate
                (mapView.view(for: annotation) as? TrackerMarkerView)?.show(vehicle)
            } else {
                let annotation = TrackerAnnotation(vehicle: vehicle)
                annotation.coordinate = coordinate
                annotations[vehicle.id] = annotation
                mapView.addAnnotation(annotation)
            }
        }
    }
}

nonisolated final class TrackerAnnotation: MLNPointAnnotation, @unchecked Sendable {
    var vehicle: UserVehicle

    init(vehicle: UserVehicle) {
        self.vehicle = vehicle
        super.init()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }
}

/// `TrackerMarker.vue`: the accent disc while fresh or aging, pulsing under 2 h, and the default paint at 80 % once stale.
final class TrackerMarkerView: MLNAnnotationView {
    private static let size: CGFloat = 28

    private let pulse = CALayer()
    private let plate = UIView()
    private let glyph = UILabel()

    init(annotation: TrackerAnnotation) {
        super.init(annotation: annotation, reuseIdentifier: nil)
        let side = Self.size
        frame = CGRect(x: 0, y: 0, width: side, height: side)
        isUserInteractionEnabled = false
        isAccessibilityElement = true
        accessibilityTraits = .button
        pulse.frame = bounds.insetBy(dx: -side * 0.3, dy: -side * 0.3)
        pulse.cornerRadius = pulse.bounds.width / 2
        layer.addSublayer(pulse)
        plate.frame = bounds
        plate.layer.cornerRadius = side / 2
        plate.layer.borderWidth = 2
        plate.layer.borderColor = UIColor.white.cgColor
        layer.shadowColor = UIColor.black.cgColor
        layer.shadowOpacity = 0.25
        layer.shadowRadius = 3
        layer.shadowOffset = CGSize(width: 0, height: 1)
        glyph.frame = plate.bounds
        glyph.textAlignment = .center
        glyph.font = UIFont(name: LucideIcon.fontName, size: 15)
        glyph.textColor = .white
        plate.addSubview(glyph)
        addSubview(plate)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    func show(_ vehicle: UserVehicle) {
        let staleness = Vehicles.staleness(vehicle)
        let muted = staleness == .stale || staleness == .veryStale
        let accent = Theme.primaryUIColor
        glyph.text = LucideIcon.glyph(Vehicles.icon(vehicle.type))
        plate.backgroundColor = muted ? .systemGray : accent
        alpha = muted ? 0.8 : 1
        pulse.removeAllAnimations()
        pulse.backgroundColor = accent.cgColor
        pulse.opacity = 0
        if staleness == .fresh, !UIAccessibility.isReduceMotionEnabled, !LaunchOptions.freezeMotion {
            let scale = CABasicAnimation(keyPath: "transform.scale")
            scale.fromValue = 0.9
            scale.toValue = 1.8
            let fade = CABasicAnimation(keyPath: "opacity")
            fade.fromValue = 0.35
            fade.toValue = 0
            let grow = CAAnimationGroup()
            grow.animations = [scale, fade]
            grow.duration = 1.75
            let loop = CAAnimationGroup()
            loop.animations = [grow]
            loop.duration = 2.5
            loop.repeatCount = .infinity
            pulse.add(loop, forKey: "pulse")
        } else if staleness == .fresh {
            pulse.opacity = 0.35
        }
        accessibilityLabel = Vehicles.displayName(vehicle)
        if let updated = vehicle.locationUpdatedAt.flatMap(ISODate.parse) {
            accessibilityValue = t(staleness.isRecent ? "general.updated" : "general.lastSeen") + " " + TimeAgo.format(updated, absoluteAfterDays: .max)
        }
    }
}
