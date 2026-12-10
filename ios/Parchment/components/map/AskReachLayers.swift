@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// Ask's travel-time area (`ask-reach`): the latest exchange's `reach` in the accent, while Ask shows on the map.
@MainActor
final class AskReachLayers {
    private static let opacity = 0.12
    private let layers = AreaLayers(sourceId: "ask-reach", fillId: "ask-reach-fill-layer", lineId: "ask-reach-line-layer")
    private var observing = false

    func attach(to style: MLNStyle, mapView: MLNMapView) {
        layers.attach(to: style, mapView: mapView)
        guard !observing else { return }
        observing = true
        observe()
    }

    private func observe() {
        let areas = withObservationTracking { () -> [AreaLayers.Area] in
            _ = Theme.primaryUIColor
            let store = AskStore.shared
            guard store.isOnMap, let reach = store.current?.reach else { return [] }
            let polygons = reach.polygons.compactMap { $0.first?.map { Coordinates(lat: $0.count > 1 ? $0[1] : 0, lng: $0.first ?? 0) } }
            return [AreaLayers.Area(id: "reach", polygons: polygons, opacity: Self.opacity)]
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        layers.show(areas)
    }
}
