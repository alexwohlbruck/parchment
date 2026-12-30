@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// Street view on the map (`setPegman`, the `mapillary-image` click): the dot and view cone, the photo-dot tap, and the
/// camera following the imagery.
@MainActor
final class StreetViewMapLayers: StreetViewMap {
    private static let photoTemplate = "default:mapillary-image"

    private weak var mapView: MLNMapView?
    private unowned let scope: WindowScope
    private var pegman: Pegman?
    private var annotation: PegmanAnnotation?
    private var pin: StreetViewPinAnnotation?

    init(scope: WindowScope) {
        self.scope = scope
    }

    func attach(to mapView: MLNMapView) {
        self.mapView = mapView
        scope.streetView.map = self
    }

    /// Opens the photo dot under a tap, or moves street view to it; false when there's none.
    func openPhoto(at point: CGPoint, hitSize: CGFloat) -> Bool {
        guard let mapView, let style = mapView.style, let id = Self.photoLayerId(), style.layer(withIdentifier: id) != nil else { return false }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        guard let feature = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [id]).first,
              let imageId = (feature.attribute(forKey: "id")).map({ "\($0)" }), !imageId.isEmpty else { return false }
        let coordinate = (feature as? MLNPointFeature)?.coordinate ?? mapView.convert(point, toCoordinateFrom: mapView)
        scope.streetView.open(StreetViewRequest(imageId: imageId, position: Coordinates(lat: coordinate.latitude, lng: coordinate.longitude)))
        return true
    }

    func flyStreetView(to point: Coordinates) {
        guard let mapView else { return }
        let center = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
        mapView.setCenter(center, zoomLevel: StreetViewRules.mapZoom(current: mapView.zoomLevel, opening: true), animated: true)
    }

    func jumpStreetView(to point: Coordinates, opening: Bool) {
        guard let mapView else { return }
        let center = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
        mapView.setCenter(center, zoomLevel: StreetViewRules.mapZoom(current: mapView.zoomLevel, opening: opening), animated: false)
    }

    func showPegman(_ pegman: Pegman?) {
        guard pegman != self.pegman, let mapView else { return }
        self.pegman = pegman
        guard let pegman else {
            if let annotation { mapView.removeAnnotation(annotation) }
            annotation = nil
            liftPin(nil)
            return
        }
        let coordinate = CLLocationCoordinate2D(latitude: pegman.position.lat, longitude: pegman.position.lng)
        if let annotation {
            if annotation.coordinate.latitude != coordinate.latitude || annotation.coordinate.longitude != coordinate.longitude {
                annotation.coordinate = coordinate
            }
        } else {
            let added = PegmanAnnotation()
            added.coordinate = coordinate
            annotation = added
            mapView.addAnnotation(added)
            liftPin(scope.map.selectedPlace?.center)
        }
        cameraChanged()
    }

    /// The map turned, tilted or zoomed, so the cone is laid again.
    func cameraChanged() {
        guard let mapView, let pegman, let annotation, let view = mapView.view(for: annotation) as? PegmanView else { return }
        view.show(pegman, mapBearing: mapView.direction, pitch: Double(mapView.camera.pitch),
                  metresPerPoint: mapView.metersPerPoint(atLatitude: pegman.position.lat))
    }

    /// Annotation views draw over every style layer, so while the cone shows, the selected pin moves into a view above
    /// it and its style layer hides.
    private func liftPin(_ point: Coordinates?) {
        guard let mapView else { return }
        if let pin { mapView.removeAnnotation(pin) }
        pin = nil
        let image = mapView.style?.image(forName: SelectedPlaceLayers.pinImage)
        mapView.style?.layer(withIdentifier: SelectedPlaceLayers.pinLayerId)?.isVisible = point == nil || image == nil
        guard let point, let image else { return }
        let added = StreetViewPinAnnotation(image: image)
        added.coordinate = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
        pin = added
        mapView.addAnnotation(added)
    }

    func view(for annotation: MLNAnnotation) -> MLNAnnotationView? {
        if let pin = annotation as? StreetViewPinAnnotation { return StreetViewPinView(annotation: pin) }
        guard let annotation = annotation as? PegmanAnnotation else { return nil }
        let view = PegmanView(annotation: annotation)
        DispatchQueue.main.async { [weak self] in self?.cameraChanged() }
        return view
    }

    /// The photo dots' style layer, as the export names it.
    private static func photoLayerId() -> String? {
        BasemapStyleService.shared.overlays()[photoTemplate]?.values.lazy.compactMap { $0["id"]?.stringValue }.first
    }
}

nonisolated final class StreetViewPinAnnotation: MLNPointAnnotation {
    let image: UIImage

    init(image: UIImage) {
        self.image = image
        super.init()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }
}

/// The `selected-poi` teardrop as a view, its tip on the place as the style layer anchors it.
private final class StreetViewPinView: MLNAnnotationView {
    private static let tipInset: CGFloat = 41 - 34.8

    init(annotation: StreetViewPinAnnotation) {
        super.init(annotation: annotation, reuseIdentifier: nil)
        isUserInteractionEnabled = false
        isAccessibilityElement = false
        let image = UIImageView(image: annotation.image)
        frame = CGRect(origin: .zero, size: annotation.image.size)
        image.frame = bounds
        addSubview(image)
        centerOffset = CGVector(dx: 0, dy: -(bounds.height / 2 - Self.tipInset))
        layer.zPosition = 1
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    override func layoutSubviews() {
        super.layoutSubviews()
        layer.zPosition = 1
    }
}
