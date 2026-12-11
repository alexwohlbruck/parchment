@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// `friend-locations-layer.ts` as annotation views: one live plate per friend sharing with the user, while the Friends
/// layer is on, with 20g's tracker plates and the user's own devices beside them. The map engine moves the views with the camera; a marker's coordinate changes only when it has drifted
/// half a pixel along its glide or dead reckoning (`markerStep`), so a still map costs nothing.
@MainActor
final class FriendMarkers {
    private weak var mapView: MLNMapView?
    private var annotations: [String: FriendAnnotation] = [:]
    private var tracks: [String: MovementInterpolation.Track] = [:]
    private var samples: [String: Date] = [:]
    private var pacing: [String: Task<Void, Never>] = [:]
    private var images: [URL: UIImage] = [:]
    private let trackers = TrackerMarkers()
    private let devices = DeviceMarkers()

    func attach(to mapView: MLNMapView) {
        trackers.attach(to: mapView)
        devices.attach(to: mapView)
        guard self.mapView !== mapView else { return }
        self.mapView = mapView
        observe()
    }

    func view(for annotation: MLNAnnotation) -> MLNAnnotationView? {
        if let tracker = trackers.view(for: annotation) { return tracker }
        if let device = devices.view(for: annotation) { return device }
        guard let annotation = annotation as? FriendAnnotation else { return nil }
        let view = FriendMarkerView(annotation: annotation)
        view.show(annotation.marker, image: annotation.marker.pictureURL.flatMap { images[$0] })
        return view
    }

    /// A tap on a plate opens that friend; false when there's none under the point.
    func tap(at point: CGPoint) -> Bool {
        guard VehiclesStore.shared.picking == nil else { return false }
        if trackers.tap(at: point) { return true }
        if devices.tap(at: point) { return true }
        guard let mapView else { return false }
        for annotation in annotations.values {
            guard let view = mapView.view(for: annotation), !view.isHidden,
                  view.frame.insetBy(dx: -8, dy: -8).contains(point) else { continue }
            Router.shared.push(.friendDetail(handle: annotation.marker.handle))
            return true
        }
        return false
    }

    // MARK: Store

    private func observe() {
        let markers = withObservationTracking {
            Self.markers(now: LocationSharingStore.shared.tick)
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        apply(markers)
    }

    private static func markers(now: Date) -> [FriendMarker] {
        guard LayersStore.shared.isFriendsLayerVisible, FriendsStore.shared.canReadSocial else { return [] }
        return FriendLocationsStore.shared.mapEntries.map { entry in
            let friend = FriendsStore.shared.friend(handle: entry.friendHandle)
            return FriendMarker(handle: entry.friendHandle, name: entry.displayName,
                                initials: Friendship.initials(entry.displayName),
                                pictureURL: friend?.pictureURL(server: AuthStore.shared.server),
                                location: entry.location, updatedAt: entry.updatedAt, stale: entry.isStale(now: now))
        }
    }

    private func apply(_ markers: [FriendMarker]) {
        guard let mapView else { return }
        let keep = Set(markers.map { Handle.canonical($0.handle) })
        for (key, annotation) in annotations where !keep.contains(key) {
            mapView.removeAnnotation(annotation)
            annotations[key] = nil
            tracks[key] = nil
            samples[key] = nil
            pacing.removeValue(forKey: key)?.cancel()
        }
        for marker in markers {
            let key = Handle.canonical(marker.handle)
            if let annotation = annotations[key] {
                if annotation.marker.look != marker.look {
                    annotation.marker = marker
                    (mapView.view(for: annotation) as? FriendMarkerView)?.show(marker, image: marker.pictureURL.flatMap { images[$0] })
                } else {
                    annotation.marker = marker
                }
            } else {
                let annotation = FriendAnnotation(marker: marker)
                annotation.coordinate = marker.location.coordinates.clLocation
                annotations[key] = annotation
                mapView.addAnnotation(annotation)
            }
            if samples[key] != marker.updatedAt {
                samples[key] = marker.updatedAt
                moveTo(marker, key: key)
            }
            loadPicture(marker)
        }
    }

    // MARK: Motion

    private func moveTo(_ marker: FriendMarker, key: String) {
        guard let annotation = annotations[key] else { return }
        let now = Date.now.timeIntervalSince1970 * 1000
        let fresh = now - marker.location.timestamp <= MovementInterpolation.stalenessCapSeconds * 1000
        let sample = MovementInterpolation.Sample(position: marker.location.coordinates, speed: fresh ? marker.location.speed : nil,
                                                  heading: fresh ? marker.location.heading : nil, timestampMs: marker.location.timestamp)
        let rendered = tracks[key] == nil ? nil : annotation.coordinate.coordinates
        let track = MovementInterpolation.buildTrack(rendered: rendered, previous: tracks[key], sample: sample, now: now)
        tracks[key] = track
        pacing.removeValue(forKey: key)?.cancel()
        if UIAccessibility.isReduceMotionEnabled || LaunchOptions.freezeMotion {
            annotation.coordinate = sample.position.clLocation
            return
        }
        pacing[key] = Task { [weak self] in
            while !Task.isCancelled, let self, let mapView = self.mapView, let annotation = self.annotations[key] {
                let step = MarkerPace.step({ MovementInterpolation.predict(track, now: $0) }, now: Date.now.timeIntervalSince1970 * 1000,
                                           drawn: annotation.coordinate.coordinates,
                                           metersPerPixel: mapView.metersPerPoint(atLatitude: annotation.coordinate.latitude))
                if step.move { annotation.coordinate = step.position.clLocation }
                guard case .after(let ms) = step.next else { break }
                try? await Task.sleep(for: .milliseconds(max(16, Int(ms))))
            }
        }
    }

    private func loadPicture(_ marker: FriendMarker) {
        guard let url = marker.pictureURL, images[url] == nil else { return }
        images[url] = UIImage()
        Task { [weak self] in
            guard let (data, _) = try? await URLSession.shared.data(from: url), let image = UIImage(data: data), let self else { return }
            self.images[url] = image
            for annotation in self.annotations.values where annotation.marker.pictureURL == url {
                (self.mapView?.view(for: annotation) as? FriendMarkerView)?.show(annotation.marker, image: image)
            }
        }
    }
}

nonisolated struct FriendMarker: Equatable, Sendable {
    var handle: String
    var name: String
    var initials: String
    var pictureURL: URL?
    var location: LocationData
    var updatedAt: Date
    var stale: Bool

    /// What the plate shows; position alone never redraws it.
    var look: [String] {
        let battery = location.battery.map { String(Int($0 * 10)) } ?? "-"
        let accuracy = location.accuracy.map { String(Int($0 / 10)) } ?? "-"
        let minute = String(Int(updatedAt.timeIntervalSince1970 / 60))
        return [name, pictureURL?.absoluteString ?? "", "\(stale)", battery, "\(location.batteryCharging ?? false)", accuracy, minute]
    }
}

nonisolated final class FriendAnnotation: MLNPointAnnotation, @unchecked Sendable {
    var marker: FriendMarker

    init(marker: FriendMarker) {
        self.marker = marker
        super.init()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }
}

/// The live plate (`FriendLocationMarker.vue`): a 28 pt rounded square with the avatar or initials in the accent, a
/// pulse and an online dot while fresh, and the default paint at 80 % once stale.
final class FriendMarkerView: MLNAnnotationView {
    private static let size: CGFloat = 28

    private let pulse = CALayer()
    private let plate = UIView()
    private let picture = UIImageView()
    private let initials = UILabel()
    private let dot = UIView()

    init(annotation: FriendAnnotation) {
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
        plate.layer.cornerRadius = 8
        plate.layer.cornerCurve = .continuous
        plate.layer.borderWidth = 2
        plate.layer.borderColor = UIColor.white.cgColor
        plate.clipsToBounds = true
        layer.shadowColor = UIColor.black.cgColor
        layer.shadowOpacity = 0.25
        layer.shadowRadius = 3
        layer.shadowOffset = CGSize(width: 0, height: 1)
        picture.frame = plate.bounds
        picture.contentMode = .scaleAspectFill
        initials.frame = plate.bounds
        initials.textAlignment = .center
        initials.font = .systemFont(ofSize: 11, weight: .semibold)
        initials.textColor = .white
        plate.addSubview(initials)
        plate.addSubview(picture)
        addSubview(plate)
        dot.frame = CGRect(x: side - 7, y: side - 7, width: 10, height: 10)
        dot.backgroundColor = .systemGreen
        dot.layer.cornerRadius = 5
        dot.layer.borderWidth = 1.5
        dot.layer.borderColor = UIColor.white.cgColor
        addSubview(dot)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    func show(_ marker: FriendMarker, image: UIImage?) {
        let accent = Theme.primaryUIColor
        let real = image.flatMap { $0.size == .zero ? nil : $0 }
        picture.image = real
        picture.isHidden = real == nil
        initials.text = marker.initials
        plate.backgroundColor = marker.stale ? .systemGray : accent
        alpha = marker.stale ? 0.8 : 1
        dot.isHidden = marker.stale
        setPulse(!marker.stale, color: accent)
        accessibilityLabel = marker.name
        var value = [t(marker.stale ? "general.lastSeen" : "general.updated") + " " + TimeAgo.format(marker.updatedAt)]
        if let accuracy = marker.location.accuracy, accuracy > 30 { value.append(t("friends.map.accuracy", ["meters": Int(accuracy.rounded())])) }
        if let battery = marker.location.battery { value.append(battery.formatted(.percent.precision(.fractionLength(0)))) }
        accessibilityValue = value.joined(separator: ", ")
    }

    private func setPulse(_ on: Bool, color: UIColor) {
        pulse.removeAllAnimations()
        pulse.backgroundColor = color.cgColor
        guard on else { return pulse.opacity = 0 }
        pulse.opacity = 0.35
        pulse.transform = CATransform3DMakeScale(0.9, 0.9, 1)
        guard !UIAccessibility.isReduceMotionEnabled, !LaunchOptions.freezeMotion else { return }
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
        pulse.opacity = 0
        pulse.add(loop, forKey: "pulse")
    }
}

private extension Coordinates {
    var clLocation: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lng) }
}

private extension CLLocationCoordinate2D {
    var coordinates: Coordinates { Coordinates(lat: latitude, lng: longitude) }
}
