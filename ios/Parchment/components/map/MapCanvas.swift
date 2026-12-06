@preconcurrency import MapLibre
import SwiftUI

/// The only view that knows which map engine draws the map.
struct MapCanvas: UIViewRepresentable {
    var basemap: BasemapSelection

    func makeCoordinator() -> Coordinator {
        Coordinator(store: .shared, styles: .shared, settings: .shared)
    }

    func makeUIView(context: Context) -> MLNMapView {
        MLNOfflineStorage.shared.delegate = BasemapAssetTransform.shared
        let view = MLNMapView(frame: .zero)
        view.delegate = context.coordinator
        view.compassView.compassVisibility = .hidden
        view.logoView.isHidden = true
        view.attributionButtonPosition = .bottomLeft
        view.attributionButtonMargins = CGPoint(x: 16, y: MobileNavigation.peekHeight)
        context.coordinator.mapView = view
        context.coordinator.store.engine = context.coordinator
        context.coordinator.jump(to: context.coordinator.store.initialCamera)
        context.coordinator.load(basemap)
        return view
    }

    func updateUIView(_ view: MLNMapView, context: Context) {
        context.coordinator.load(basemap)
    }

    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate, MapEngine {
        let store: MapStore
        let styles: BasemapStyleService
        let settings: MapSettingsStore
        weak var mapView: MLNMapView?
        private var basemap: BasemapSelection?

        init(store: MapStore, styles: BasemapStyleService, settings: MapSettingsStore) {
            self.store = store
            self.styles = styles
            self.settings = settings
        }

        func load(_ selection: BasemapSelection) {
            guard selection != basemap, let mapView, let style = styles.style(for: selection) else { return }
            basemap = selection
            mapView.styleJSON = style
        }

        func jump(to camera: MapCamera) {
            guard let mapView else { return }
            let center = CLLocationCoordinate2D(latitude: camera.latitude, longitude: camera.longitude)
            mapView.setCenter(center, zoomLevel: camera.zoom, direction: camera.bearing, animated: false)
            if camera.pitch != 0 {
                let pitched = mapView.camera
                pitched.pitch = camera.pitch
                mapView.camera = pitched
            }
        }

        func resetNorth() {
            mapView?.resetNorth()
        }

        func setBottomPadding(_ padding: CGFloat) {
            guard let mapView, mapView.contentInset.bottom != padding else { return }
            var inset = mapView.contentInset
            inset.bottom = padding
            mapView.setContentInset(inset, animated: false, completionHandler: nil)
        }

        func locate() {
            guard let mapView else { return }
            mapView.showsUserLocation = true
            mapView.setUserTrackingMode(.follow, animated: true, completionHandler: nil)
        }

        /// A new style brings every layer back as exported, so the groups are applied again, as `map.service.ts` does.
        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            guard let groups = styles.layerGroups() else { return }
            let visibility = groups.visibility(
                labels: settings.labelGroups,
                basemap: settings.basemapGroups,
                indoor: settings.indoorMaps
            )
            for (id, visible) in visibility {
                style.layer(withIdentifier: id)?.isVisible = visible
            }
        }

        func mapView(_ mapView: MLNMapView, regionIsChangingWith reason: MLNCameraChangeReason) {
            store.bearing = mapView.direction
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            store.bearing = mapView.direction
        }

        func mapView(_ mapView: MLNMapView, didChange mode: MLNUserTrackingMode, animated: Bool) {
            store.isFollowingUser = mode != .none
        }
    }
}
