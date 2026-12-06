@preconcurrency import MapLibre
import SwiftUI

/// The only view that knows which map engine draws the map.
struct MapCanvas: UIViewRepresentable {
    var basemap: BasemapSelection

    func makeCoordinator() -> Coordinator {
        Coordinator(store: .shared, styles: .shared, settings: .shared)
    }

    func makeUIView(context: Context) -> CanvasMapView {
        MLNOfflineStorage.shared.delegate = BasemapAssetTransform.shared
        let view = CanvasMapView(frame: .zero)
        view.delegate = context.coordinator
        view.onResize = { [weak coordinator = context.coordinator] in coordinator?.viewDidResize() }
        view.compassView.compassVisibility = .hidden
        view.logoView.isHidden = true
        view.attributionButtonPosition = .bottomLeft
        view.attributionButtonMargins = CGPoint(x: 16, y: MobileNavigation.peekHeight)
        context.coordinator.mapView = view
        context.coordinator.store.engine = context.coordinator
        context.coordinator.load(basemap)
        return view
    }

    func updateUIView(_ view: CanvasMapView, context: Context) {
        context.coordinator.load(basemap)
    }

    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate, MapEngine {
        let store: MapStore
        let styles: BasemapStyleService
        let settings: MapSettingsStore
        weak var mapView: MLNMapView?
        private var basemap: BasemapSelection?
        private var defaultFieldOfView: CGFloat?
        private var roofEdgeOpacity: Double?
        private var hasPlacedCamera = false
        private var isUpdatingProjection = false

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
            if camera.pitch != 0 { mapView.camera = mapView.camera.pitched(to: camera.pitch) }
        }

        /// The first camera waits for a size: a zero-sized map clamps the pitch to 0.
        func viewDidResize() {
            if !hasPlacedCamera, let mapView, mapView.bounds.height > 0 {
                hasPlacedCamera = true
                jump(to: store.initialCamera)
                #if DEBUG
                if LaunchOptions.pitchCycle { cyclePitch() }
                #endif
            }
            updateCameraProjection()
        }

        #if DEBUG
        private func cyclePitch() {
            var pitch: CGFloat = 30
            Timer.scheduledTimer(withTimeInterval: 3, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated {
                    guard let mapView = self?.mapView else { return }
                    mapView.setCamera(mapView.camera.pitched(to: pitch), withDuration: 2, animationTimingFunction: nil)
                    pitch = pitch == 0 ? 30 : 0
                }
            }
        }
        #endif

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
            roofEdgeOpacity = nil
            updateCameraProjection()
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
            updateCameraProjection()
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            store.bearing = mapView.direction
            updateCameraProjection()
        }

        /// The plan view, as `maplibre-strategy.ts` applies it: a near-orthographic camera when flat on, the
        /// perspective camera at any pitch. Runs before the frame the camera change draws.
        func updateCameraProjection() {
            // Setting the field of view finishes a running camera animation first, whose did-change lands back here.
            guard let mapView, !isUpdatingProjection else { return }
            isUpdatingProjection = true
            defer { isUpdatingProjection = false }
            let current = mapView.fieldOfView
            let defaultFieldOfView = defaultFieldOfView ?? current
            self.defaultFieldOfView = defaultFieldOfView

            let pitch = Double(mapView.camera.pitch)
            let topDown = PlanView.isTopDown(pitch: pitch, globeRendering: store.isGlobeRendering)
            updateRoofEdge(pitch: pitch)
            let wanted = topDown ? CGFloat(PlanView.orthoFOV) : defaultFieldOfView
            if abs(current - wanted) >= 0.001 { mapView.fieldOfView = wanted }
            // After the field of view: the planes scale with the camera distance it decides.
            mapView.nearFarZ = topDown ? planClipPlanes(mapView) : MLNNearFarZ()
        }

        private func planClipPlanes(_ mapView: MLNMapView) -> MLNNearFarZ {
            let planes = PlanView.planClipPlanes(fov: Double(mapView.fieldOfView), viewHeight: Double(mapView.bounds.height))
            return MLNNearFarZ(nearZ: planes.nearZ, farZ: planes.farZ)
        }

        private func updateRoofEdge(pitch: Double) {
            guard let layer = mapView?.style?.layer(withIdentifier: BuildingPaint.roofEdgeLayer) as? MLNLineStyleLayer else { return }
            let opacity = PlanView.roofEdgeOpacity(pitch: pitch)
            guard opacity != roofEdgeOpacity else { return }
            roofEdgeOpacity = opacity
            layer.lineOpacity = NSExpression(forConstantValue: opacity)
        }

        func mapView(_ mapView: MLNMapView, didChange mode: MLNUserTrackingMode, animated: Bool) {
            store.isFollowingUser = mode != .none
        }
    }
}

/// Reports size changes, which the plan view's clip planes scale with.
final class CanvasMapView: MLNMapView {
    var onResize: (() -> Void)?
    private var lastSize: CGSize = .zero

    override func layoutSubviews() {
        super.layoutSubviews()
        guard bounds.size != lastSize else { return }
        lastSize = bounds.size
        onResize?()
    }
}

private extension MLNMapCamera {
    /// Tilted about the centre at the same zoom: a camera's pitch alone keeps its altitude, which zooms out as it tilts.
    func pitched(to pitch: CGFloat) -> MLNMapCamera {
        let camera = copy() as! MLNMapCamera
        let distance = camera.viewingDistance
        camera.pitch = pitch
        camera.viewingDistance = distance
        return camera
    }
}
