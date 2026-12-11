@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// The crosshair a vehicle's location is aimed with while touch picks it (`VehiclesStore.startPick`).
@MainActor
final class VehiclePickLayers {
    private let placement = PlacementAim()
    private var store: VehiclesStore { .shared }

    func install(on mapView: MLNMapView) {
        placement.install(on: mapView) { [weak self] mode in
            guard let store = self?.store, store.picking != nil, store.placementMode != mode else { return }
            store.placementMode = mode
        }
        observe()
    }

    private func observe() {
        withObservationTracking {
            _ = store.picking
            _ = store.placementMode
            _ = MapStore.shared.visibleArea
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        cameraDidChange()
    }

    func cameraDidChange() {
        let aimed = placement.aim(store.picking != nil && store.placementMode == .crosshair)
        store.crosshair = aimed.map { Coordinates(lat: $0.position[1], lng: $0.position[0]) }
    }
}
