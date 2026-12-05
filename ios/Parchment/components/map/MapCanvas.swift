@preconcurrency import MapLibre
import SwiftUI

/// The only view that knows which map engine draws the map.
struct MapCanvas: UIViewRepresentable {
    private static let styleURL = URL(string: "https://demotiles.maplibre.org/style.json")!

    func makeCoordinator() -> Coordinator {
        Coordinator(store: .shared)
    }

    func makeUIView(context: Context) -> MLNMapView {
        let view = MLNMapView(frame: .zero, styleURL: Self.styleURL)
        view.delegate = context.coordinator
        view.compassView.compassVisibility = .hidden
        view.logoView.isHidden = true
        view.attributionButtonPosition = .bottomLeft
        view.attributionButtonMargins = CGPoint(x: 16, y: MobileNavigation.peekHeight)
        context.coordinator.mapView = view
        context.coordinator.store.engine = context.coordinator
        return view
    }

    func updateUIView(_ view: MLNMapView, context: Context) {}

    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate, MapEngine {
        let store: MapStore
        weak var mapView: MLNMapView?

        init(store: MapStore) {
            self.store = store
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
