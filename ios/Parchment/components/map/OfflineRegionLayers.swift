@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// `useOfflineRegionLayer`: every listed area as a rectangle while the Offline maps page shows, the pressed one darker.
@MainActor
final class OfflineRegionLayers {
    private static let opacity = 0.1
    private static let highlightOpacity = 0.28

    private let layers = AreaLayers(sourceId: "offline-regions", fillId: "offline-regions-fill-layer", lineId: "offline-regions-line-layer")
    private var observing = false

    func attach(to style: MLNStyle, mapView: MLNMapView) {
        layers.attach(to: style, mapView: mapView)
        guard !observing else { return }
        observing = true
        observe()
    }

    /// The area under a tap, while the page shows.
    func area(at point: CGPoint, hitSize: CGFloat) -> String? {
        OfflineStore.shared.overlay == nil ? nil : layers.area(at: point, hitSize: hitSize)
    }

    private func observe() {
        let areas = withObservationTracking { () -> [AreaLayers.Area] in
            _ = Theme.primaryUIColor
            return Self.areas()
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        layers.show(areas)
    }

    private static func areas() -> [AreaLayers.Area] {
        guard let overlay = OfflineStore.shared.overlay else { return [] }
        return OfflineStore.shared.regions.map { region in
            let b = region.bounds
            let ring = [Coordinates(lat: b.south, lng: b.west), Coordinates(lat: b.south, lng: b.east), Coordinates(lat: b.north, lng: b.east),
                        Coordinates(lat: b.north, lng: b.west), Coordinates(lat: b.south, lng: b.west)]
            return AreaLayers.Area(id: region.id, polygons: [ring], opacity: region.id == overlay.highlighted ? highlightOpacity : opacity)
        }
    }
}
