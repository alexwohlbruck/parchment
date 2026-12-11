import Foundation
import Testing
import simd
@testable import Parchment

private func close(_ a: Double, _ b: Double, _ tolerance: Double = 1e-9) -> Bool { abs(a - b) <= tolerance }
private func close(_ a: SIMD2<Double>?, _ b: SIMD2<Double>, _ tolerance: Double = 1e-9) -> Bool {
    guard let a else { return false }
    return close(a.x, b.x, tolerance) && close(a.y, b.y, tolerance)
}

/// Identity rotation, so camera rays equal world rays, as in the mapillary-js reference values.
private func camera(_ type: String, parameters: [Double]? = nil, width: Double, height: Double) -> PanoramaCameraModel {
    .mapillary(cameraType: type, parameters: parameters, width: width, height: height, rotation: [0, 0, 0], compass: nil)
}

private func level(_ type: String, compass: Double, focal: Double = 0.8, width: Double = 4000, height: Double = 3000) -> PanoramaCameraModel {
    .mapillary(cameraType: type, parameters: [focal], width: width, height: height, rotation: nil, compass: compass)
}

struct PanoramaCameraTests {
    @Test func cameraTypeFromMapillary() {
        #expect(PanoramaCameraType(raw: "equirectangular") == .spherical)
        #expect(PanoramaCameraType(raw: "spherical") == .spherical)
        #expect(PanoramaCameraType(raw: "fisheye") == .fisheye)
        #expect(PanoramaCameraType(raw: "brown") == .perspective)
        #expect(PanoramaCameraType(raw: nil) == .perspective)
    }

    @Test func zoomAndFieldOfView() {
        #expect(close(PanoramaCamera.verticalFOV(zoom: 0), 60))
        #expect(close(PanoramaCamera.verticalFOV(zoom: 3), 8.25562, 1e-5))
        #expect(close(PanoramaCamera.verticalFOV(zoom: 5), PanoramaCamera.verticalFOV(zoom: 3)))
        #expect(close(PanoramaCamera.zoom(verticalFOV: PanoramaCamera.verticalFOV(zoom: 1.7)), 1.7))
        #expect(close(PanoramaCamera.horizontalFOV(verticalFOV: 60, aspect: 1), 60))
        #expect(close(PanoramaCamera.horizontalFOV(verticalFOV: 90, aspect: 2), 2 * atan(2) * 180 / .pi))
    }

    @Test func angleAxisToMatrix() {
        #expect(PanoramaCamera.angleAxisMatrix(.zero) == matrix_identity_double3x3)
        let quarterAboutZ = PanoramaCamera.angleAxisMatrix(SIMD3(0, 0, .pi / 2))
        let turned = quarterAboutZ * SIMD3<Double>(1, 0, 0)
        #expect(simd_distance(turned, SIMD3(0, 1, 0)) < 1e-12)
        let aboutX = PanoramaCamera.angleAxisMatrix(SIMD3(.pi / 2, 0, 0)) * SIMD3<Double>(0, 1, 0)
        #expect(simd_distance(aboutX, SIMD3(0, 0, 1)) < 1e-12)
    }

    @Test func compassFallbackFacesTheCompass() {
        let model = level("perspective", compass: 37)
        #expect(close(model.heading, 37))
        #expect(close(model.pitch, 0))
        let fallback = PanoramaCameraModel.mapillary(cameraType: nil, parameters: nil, width: nil, height: nil, rotation: nil, compass: 250)
        #expect(close(fallback.heading, 250))
        #expect(fallback.focal == 1)
    }

    @Test func computedRotationGivesTheImageHeading() {
        // Camera z forward rotated onto ENU north: x right → east, y down → -up.
        let northFacing = simd_double3x3(rows: [SIMD3<Double>(1, 0, 0), SIMD3(0, 0, -1), SIMD3(0, 1, 0)])
        let q = simd_quatd(northFacing)
        let model = PanoramaCameraModel.mapillary(cameraType: "spherical", parameters: nil, width: 2, height: 1,
                                                  rotation: [q.axis.x * q.angle, q.axis.y * q.angle, q.axis.z * q.angle], compass: 123)
        #expect(close(model.heading, 0, 1e-9) || close(model.heading, 360, 1e-9))
    }

    @Test func centreRayProjectsToTheMiddle() {
        let forward = SIMD3<Double>(0, 0, 1)
        #expect(close(camera("perspective", parameters: [0.9, -0.1, 0.02], width: 3000, height: 2000).project(forward), SIMD2(0.5, 0.5)))
        #expect(close(camera("fisheye", parameters: [0.5, 0.05, -0.01], width: 2000, height: 2000).project(forward), SIMD2(0.5, 0.5)))
        #expect(close(camera("spherical", width: 4000, height: 2000).project(forward), SIMD2(0.5, 0.5)))
    }

    // Expected values from mapillary-js 4.1.2 `Transform.projectBasic` with the same parameters.
    @Test func projectionsMatchMapillary() {
        let perspective = camera("perspective", parameters: [0.9, -0.1, 0.02], width: 3000, height: 2000)
        #expect(close(perspective.project(SIMD3(0.3, -0.2, 1)), SIMD2(0.76658126, 0.23341874)))
        #expect(perspective.project(SIMD3(0.3, -0.2, -1)) == nil)

        let fisheye = camera("fisheye", parameters: [0.5, 0.05, -0.01], width: 2000, height: 2000)
        #expect(close(fisheye.radialPeak ?? 0, 2.4933893731281325))
        #expect(close(fisheye.project(SIMD3(0.4, 0.25, 1)), SIMD2(0.6886229569326794, 0.6178893480829246)))

        let spherical = camera("spherical", width: 4000, height: 2000)
        #expect(close(spherical.project(SIMD3(1, -1, 0)), SIMD2(0.75, 0.25)))
        #expect(close(spherical.project(SIMD3(0, 0, -1)), SIMD2(1, 0.5)))
    }

    @Test func perspectiveFrameCorners() {
        let photo = camera("perspective", parameters: [0.8], width: 4000, height: 3000)
        let halfWidth = 0.5 / 0.8, halfHeight = 0.5 / (4.0 / 3) / 0.8
        #expect(close(photo.project(SIMD3(-halfWidth, -halfHeight, 1) * 0.98 + SIMD3(0, 0, 0.02)), SIMD2(0.01, 0.01)))
        #expect(close(photo.project(SIMD3(halfWidth, halfHeight, 1) * 0.98 + SIMD3(0, 0, 0.02)), SIMD2(0.99, 0.99)))
        #expect(photo.project(SIMD3(halfWidth * 1.01, 0, 1)) == nil)
    }

    @Test func screenRays() {
        let view = PanoramaAngles(heading: 350, pitch: 10, zoom: 0)
        let centre = PanoramaCamera.rayAngles(at: .zero, view: view, viewportAspect: 0.5)
        #expect(close(centre.heading, 350))
        #expect(close(centre.pitch, 10))

        let level = PanoramaAngles(heading: 20, pitch: 0, zoom: 0)
        let top = PanoramaCamera.rayAngles(at: SIMD2(0, 1), view: level, viewportAspect: 0.5)
        #expect(close(top.heading, 20))
        #expect(close(top.pitch, 30))
        let right = PanoramaCamera.rayAngles(at: SIMD2(1, 0), view: level, viewportAspect: 2)
        let halfWidth = PanoramaCamera.horizontalFOV(verticalFOV: 60, aspect: 2) / 2
        #expect(close(right.heading, 20 + halfWidth))
        #expect(close(right.pitch, 0))
    }

    @Test func screenRayReachesTheImage() {
        let model = level("perspective", compass: 90)
        let view = PanoramaAngles(heading: model.heading, pitch: model.pitch, zoom: 0)
        let screenToCamera = model.worldToCamera * PanoramaCamera.screenToWorld(view, viewportAspect: 1)
        let ray = screenToCamera * SIMD3<Double>(0, 0, 1)
        #expect(close(model.project(ray), SIMD2(0.5, 0.5)))
    }

    @Test func zoomKeepsTheAnchorUnderTheFinger() {
        let view = PanoramaAngles(heading: 100, pitch: -5, zoom: 0.5)
        let anchor = SIMD2(0.4, -0.3)
        let before = PanoramaCamera.rayAngles(at: anchor, view: view, viewportAspect: 0.6)
        let zoomed = PanoramaCamera.zoom(view, to: 1.5, anchoredAt: anchor, viewportAspect: 0.6)
        let after = PanoramaCamera.rayAngles(at: anchor, view: zoomed, viewportAspect: 0.6)
        #expect(zoomed.zoom == 1.5)
        #expect(close(after.heading, before.heading, 1e-3))
        #expect(close(after.pitch, before.pitch, 1e-3))
    }

    @Test func dragMovesContentWithTheFinger() {
        let view = PanoramaAngles(heading: 5, pitch: 0, zoom: 0)
        let dragged = PanoramaCamera.look(view, dragBy: SIMD2(100, 50), viewHeight: 600)
        #expect(close(dragged.heading, 355))
        #expect(close(dragged.pitch, 5))
    }

    @Test func photoClampKeepsTheViewInsideTheFrame() {
        let photo = level("perspective", compass: 0, focal: 0.5, width: 4000, height: 3000)
        let frame = try! #require(photo.frameHalfAngles)
        #expect(close(frame.x, 45))
        #expect(close(frame.y, atan(0.75) * 180 / .pi))

        let far = photo.clamped(PanoramaAngles(heading: 80, pitch: -60, zoom: 0), viewportAspect: 1)
        #expect(close(far.heading, 15))
        #expect(close(far.pitch, -(frame.y - 30)))

        let left = photo.clamped(PanoramaAngles(heading: 300, pitch: 0, zoom: 0), viewportAspect: 1)
        #expect(close(left.heading, 345))

        let tooWide = photo.clamped(PanoramaAngles(heading: 30, pitch: 20, zoom: 0), viewportAspect: 3)
        #expect(close(tooWide.heading, 0))

        let inside = PanoramaAngles(heading: 5, pitch: 2, zoom: 1)
        #expect(photo.clamped(inside, viewportAspect: 1) == inside)
    }

    @Test func panoramaClampOnlyLimitsPitch() {
        let pano = camera("spherical", width: 2, height: 1)
        let clamped = pano.clamped(PanoramaAngles(heading: 725, pitch: 89, zoom: 4), viewportAspect: 1)
        #expect(close(clamped.heading, 5))
        #expect(clamped.pitch == 85)
        #expect(clamped.zoom == 3)
    }
}
