import CoreLocation
@preconcurrency import MapLibre
import Testing
@testable import Parchment

@MainActor
struct PointerZoomAnchorTests {
    private func map(inset: UIEdgeInsets, pitch: CGFloat) -> MLNMapView {
        let view = MLNMapView(frame: CGRect(x: 0, y: 0, width: 1400, height: 900))
        view.contentInset = inset
        view.setCenter(CLLocationCoordinate2D(latitude: 40.6782, longitude: -73.9442), zoomLevel: 12, animated: false)
        let camera = view.camera
        camera.pitch = pitch
        view.setCamera(camera, animated: false)
        return view
    }

    @Test(arguments: [
        (UIEdgeInsets.zero, CGFloat(0)),
        (UIEdgeInsets(top: 0, left: 320, bottom: 0, right: 0), CGFloat(0)),
        (UIEdgeInsets(top: 60, left: 320, bottom: 240, right: 0), CGFloat(0)),
        (UIEdgeInsets(top: 60, left: 320, bottom: 240, right: 0), CGFloat(45)),
    ])
    func keepsThePointUnderThePointer(inset: UIEdgeInsets, pitch: CGFloat) throws {
        let view = map(inset: inset, pitch: pitch)
        for anchor in [CGPoint(x: 500, y: 300), CGPoint(x: 1200, y: 700), CGPoint(x: 900, y: 450)] {
            for step in [0.125, -0.125, 0.5, -0.5] {
                let drift = try #require(MapPointerGestures.zoom(view, to: view.zoomLevel + step, keeping: anchor))
                #expect(abs(drift.dx) < 1 && abs(drift.dy) < 1, "drift \(drift) at \(anchor), step \(step)")
            }
        }
    }
}
