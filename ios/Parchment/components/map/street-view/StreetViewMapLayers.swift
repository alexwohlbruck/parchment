@preconcurrency import MapLibre
import UIKit

/// Street view on the map (`setPegman`, the `mapillary-image` click): the dot and view cone, the photo-dot tap, and the
/// camera following the imagery.
@MainActor
final class StreetViewMapLayers: StreetViewMap {
    private static let photoTemplate = "default:mapillary-image"

    private weak var mapView: MLNMapView?
    private var pegman: Pegman?
    private var annotation: PegmanAnnotation?

    func attach(to mapView: MLNMapView) {
        self.mapView = mapView
        StreetViewStore.shared.map = self
    }

    /// Opens the photo dot under a tap, or moves street view to it; false when there's none.
    func openPhoto(at point: CGPoint, hitSize: CGFloat) -> Bool {
        guard let mapView, let style = mapView.style, let id = Self.photoLayerId(), style.layer(withIdentifier: id) != nil else { return false }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        guard let feature = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [id]).first,
              let imageId = (feature.attribute(forKey: "id")).map({ "\($0)" }), !imageId.isEmpty else { return false }
        let coordinate = (feature as? MLNPointFeature)?.coordinate ?? mapView.convert(point, toCoordinateFrom: mapView)
        StreetViewStore.shared.open(StreetViewRequest(imageId: imageId, position: Coordinates(lat: coordinate.latitude, lng: coordinate.longitude)))
        return true
    }

    func flyStreetView(to point: Coordinates) {
        guard let mapView else { return }
        let camera = mapView.camera.copy() as! MLNMapCamera
        camera.centerCoordinate = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
        mapView.fly(to: camera, completionHandler: nil)
    }

    func jumpStreetView(to point: Coordinates) {
        mapView?.setCenter(CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng), animated: false)
    }

    func showPegman(_ pegman: Pegman?) {
        guard pegman != self.pegman, let mapView else { return }
        self.pegman = pegman
        guard let pegman else {
            if let annotation { mapView.removeAnnotation(annotation) }
            annotation = nil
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
        }
        cameraChanged()
    }

    /// The map turned, tilted or zoomed, so the cone is laid again.
    func cameraChanged() {
        guard let mapView, let pegman, let annotation, let view = mapView.view(for: annotation) as? PegmanView else { return }
        view.show(pegman, mapBearing: mapView.direction, pitch: Double(mapView.camera.pitch),
                  metresPerPoint: mapView.metersPerPoint(atLatitude: pegman.position.lat))
    }

    func view(for annotation: MLNAnnotation) -> MLNAnnotationView? {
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
