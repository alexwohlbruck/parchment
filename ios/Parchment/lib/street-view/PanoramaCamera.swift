import Foundation
import simd

/// Where the view looks: world heading in degrees clockwise from north, pitch in degrees (up is positive), zoom 0...3.
nonisolated struct PanoramaAngles: Equatable, Sendable {
    var heading: Double
    var pitch: Double
    var zoom: Double
}

nonisolated enum PanoramaCameraType: Int32, Sendable {
    case spherical = 0
    case perspective = 1
    case fisheye = 2

    init(raw: String?) {
        switch raw {
        case "spherical", "equirectangular": self = .spherical
        case "fisheye": self = .fisheye
        default: self = .perspective
        }
    }
}

/// One image's camera, ported from mapillary-js `Transform`. World frame is east-north-up; camera frame is OpenSfM (x right, y down, z forward).
nonisolated struct PanoramaCameraModel: Equatable, Sendable {
    var type: PanoramaCameraType
    var focal: Double
    var k1: Double
    var k2: Double
    /// Image width over height.
    var aspect: Double
    var worldToCamera: simd_double3x3

    /// `compass` is `computed_compass_angle ?? compass_angle`; it is used only when `rotation` (`computed_rotation`) is missing.
    static func mapillary(
        cameraType: String?,
        parameters: [Double]?,
        width: Double?,
        height: Double?,
        rotation: [Double]?,
        compass: Double?
    ) -> PanoramaCameraModel {
        let type = PanoramaCameraType(raw: cameraType)
        let parameters = parameters ?? []
        let focal = parameters.first.flatMap { $0 > 0 ? $0 : nil } ?? 1
        let aspect: Double = if let width, let height, width > 0, height > 0 {
            width / height
        } else {
            1
        }
        let worldToCamera: simd_double3x3 = if let r = rotation, r.count == 3 {
            PanoramaCamera.angleAxisMatrix(SIMD3(r[0], r[1], r[2]))
        } else {
            PanoramaCamera.levelRotation(heading: compass ?? 0)
        }
        return PanoramaCameraModel(
            type: type,
            focal: type == .spherical ? 1 : focal,
            k1: type == .spherical ? 0 : parameters.count > 1 ? parameters[1] : 0,
            k2: type == .spherical ? 0 : parameters.count > 2 ? parameters[2] : 0,
            aspect: aspect,
            worldToCamera: worldToCamera
        )
    }

    var isSpherical: Bool { type == .spherical }

    /// The camera's forward axis in world (ENU) coordinates.
    var forward: SIMD3<Double> { worldToCamera.transpose * SIMD3(0, 0, 1) }

    /// World heading and pitch of the image centre, so the screen can open facing it.
    var heading: Double { PanoramaCamera.angles(of: forward).heading }
    var pitch: Double { PanoramaCamera.angles(of: forward).pitch }

    /// `scale_x` / `scale_y` of mapillary-js's shaders: maps SfM units (largest side = 1) to texture units.
    var textureScale: SIMD2<Double> {
        aspect >= 1 ? SIMD2(1, aspect) : SIMD2(1 / aspect, 1)
    }

    /// Radius past which the distortion polynomial stops increasing (`Transform._getRadialPeak`).
    var radialPeak: Double? {
        let a = 5 * k2, b = 3 * k1
        guard a != 0 else { return nil }
        let discriminant = b * b - 4 * a
        guard discriminant >= 0 else { return nil }
        let root1 = (-b - sqrt(discriminant)) / 2 / a
        let root2 = (-b + sqrt(discriminant)) / 2 / a
        let low = min(root1, root2), high = max(root1, root2)
        return low > 0 ? sqrt(low) : high > 0 ? sqrt(high) : nil
    }

    /// Texture coordinate (origin top-left, 0...1) of a camera-frame ray, or nil when it falls behind the camera or outside the frame.
    func project(_ ray: SIMD3<Double>) -> SIMD2<Double>? {
        switch type {
        case .spherical:
            let b = simd_normalize(ray)
            let lon = atan2(b.x, b.z)
            let lat = asin(-b.y)
            return SIMD2(0.5 + lon / (2 * .pi), 0.5 - lat / .pi)
        case .perspective:
            guard ray.z > 0 else { return nil }
            let n = SIMD2(ray.x, ray.y) / ray.z
            var r2 = simd_length_squared(n)
            if let peak = radialPeak, r2 > peak * peak { r2 = peak * peak }
            let d = 1 + k1 * r2 + k2 * r2 * r2
            return inFrame(textureScale * focal * d * n + 0.5)
        case .fisheye:
            guard ray.z > 0 else { return nil }
            let r = simd_length(SIMD2(ray.x, ray.y))
            guard r > 0 else { return SIMD2(0.5, 0.5) }
            var theta = atan2(r, ray.z)
            if let peak = radialPeak, theta > peak { theta = peak }
            let theta2 = theta * theta
            let s = focal * theta * (1 + theta2 * (k1 + theta2 * k2)) / r
            return inFrame(textureScale * s * SIMD2(ray.x, ray.y) + 0.5)
        }
    }

    /// Half the angle the frame spans across and down its centre lines, in degrees; nil for panoramas.
    var frameHalfAngles: SIMD2<Double>? {
        guard !isSpherical else { return nil }
        let edges = 0.5 / textureScale / focal
        return SIMD2(halfAngle(distortedRadius: edges.x), halfAngle(distortedRadius: edges.y)) * 180 / .pi
    }

    private func halfAngle(distortedRadius: Double) -> Double {
        let undistorted = distortedRadius / distortion(distortedRadius: distortedRadius)
        return type == .fisheye ? undistorted : atan(undistorted)
    }

    /// `Transform._distortionFromDistortedRadius`: solves y = d(x)·x for d.
    private func distortion(distortedRadius: Double) -> Double {
        var d = 1.0
        for _ in 0..<10 {
            var radius = distortedRadius / d
            if let peak = radialPeak, radius > peak { radius = peak }
            let r2 = radius * radius
            d = 1 + k1 * r2 + k2 * r2 * r2
        }
        return d
    }

    private func inFrame(_ uv: SIMD2<Double>) -> SIMD2<Double>? {
        (0...1).contains(uv.x) && (0...1).contains(uv.y) ? uv : nil
    }

    /// Keeps the view's pitch within ±85° and, on a photo, its heading and pitch inside the frame where the frame is wider than the view.
    func clamped(_ view: PanoramaAngles, viewportAspect: Double) -> PanoramaAngles {
        var result = view
        result.zoom = min(max(view.zoom, 0), PanoramaCamera.maxZoom)
        result.heading = PanoramaCamera.normalizedHeading(view.heading)
        if let frame = frameHalfAngles {
            let vertical = PanoramaCamera.verticalFOV(zoom: result.zoom)
            let horizontal = PanoramaCamera.horizontalFOV(verticalFOV: vertical, aspect: viewportAspect)
            let headingSlack = max(0, frame.x - horizontal / 2)
            let pitchSlack = max(0, frame.y - vertical / 2)
            let offset = PanoramaCamera.headingDelta(from: heading, to: result.heading)
            result.heading = PanoramaCamera.normalizedHeading(heading + min(max(offset, -headingSlack), headingSlack))
            result.pitch = min(max(result.pitch, pitch - pitchSlack), pitch + pitchSlack)
        }
        result.pitch = min(max(result.pitch, -PanoramaCamera.maxPitch), PanoramaCamera.maxPitch)
        return result
    }
}

/// View maths shared by the renderer and its gestures. Screen points are NDC: x right, y up, both -1...1 across the viewport.
nonisolated enum PanoramaCamera {
    static let maxZoom = 3.0
    static let maxPitch = 85.0
    private static let restingHalfFOVTangent = tan(30 * Double.pi / 180)

    /// `RenderCamera`: vertical FOV in degrees = 2·atan(tan(30°) / 2^zoom).
    static func verticalFOV(zoom: Double) -> Double {
        let z = min(max(zoom, 0), maxZoom)
        return 2 * atan(restingHalfFOVTangent / pow(2, z)) * 180 / .pi
    }

    static func zoom(verticalFOV: Double) -> Double {
        let z = log2(restingHalfFOVTangent / tan(verticalFOV / 2 * .pi / 180))
        return min(max(z, 0), maxZoom)
    }

    static func horizontalFOV(verticalFOV: Double, aspect: Double) -> Double {
        2 * atan(aspect * tan(verticalFOV / 2 * .pi / 180)) * 180 / .pi
    }

    static func normalizedHeading(_ heading: Double) -> Double {
        let h = heading.truncatingRemainder(dividingBy: 360)
        return h < 0 ? h + 360 : h
    }

    /// Signed shortest turn from one heading to another, -180...180.
    static func headingDelta(from a: Double, to b: Double) -> Double {
        let d = normalizedHeading(b - a)
        return d > 180 ? d - 360 : d
    }

    /// Unit ENU vector for a heading and pitch in degrees.
    static func direction(heading: Double, pitch: Double) -> SIMD3<Double> {
        let h = heading * .pi / 180, p = pitch * .pi / 180
        return SIMD3(cos(p) * sin(h), cos(p) * cos(h), sin(p))
    }

    static func angles(of direction: SIMD3<Double>) -> (heading: Double, pitch: Double) {
        let d = simd_normalize(direction)
        let heading = normalizedHeading(atan2(d.x, d.y) * 180 / .pi)
        return (heading, asin(min(max(d.z, -1), 1)) * 180 / .pi)
    }

    /// Maps an NDC point (x, y, 1) to its world ray, unnormalised. `fovScale` narrows or widens the view's FOV beyond the zoom range.
    static func screenToWorld(_ view: PanoramaAngles, viewportAspect: Double, fovScale: Double = 1) -> simd_double3x3 {
        let h = view.heading * .pi / 180, p = view.pitch * .pi / 180
        let right = SIMD3(cos(h), -sin(h), 0)
        let up = SIMD3(-sin(p) * sin(h), -sin(p) * cos(h), cos(p))
        let tangent = tan(verticalFOV(zoom: view.zoom) * fovScale / 2 * .pi / 180)
        return simd_double3x3(columns: (
            right * tangent * viewportAspect,
            up * tangent,
            direction(heading: view.heading, pitch: view.pitch)
        ))
    }

    /// World heading and pitch of the ray through an NDC point.
    static func rayAngles(at ndc: SIMD2<Double>, view: PanoramaAngles, viewportAspect: Double) -> (heading: Double, pitch: Double) {
        angles(of: screenToWorld(view, viewportAspect: viewportAspect) * SIMD3(ndc.x, ndc.y, 1))
    }

    /// Changes zoom while keeping the world point under an NDC point fixed there.
    static func zoom(_ view: PanoramaAngles, to zoom: Double, anchoredAt ndc: SIMD2<Double>, viewportAspect: Double) -> PanoramaAngles {
        let target = rayAngles(at: ndc, view: view, viewportAspect: viewportAspect)
        var result = PanoramaAngles(heading: view.heading, pitch: view.pitch, zoom: min(max(zoom, 0), maxZoom))
        for _ in 0..<6 {
            let current = rayAngles(at: ndc, view: result, viewportAspect: viewportAspect)
            result.heading = normalizedHeading(result.heading + headingDelta(from: current.heading, to: target.heading))
            result.pitch += target.pitch - current.pitch
        }
        return result
    }

    /// Turns the view by a drag in points so the content follows the finger.
    static func look(_ view: PanoramaAngles, dragBy translation: SIMD2<Double>, viewHeight: Double) -> PanoramaAngles {
        guard viewHeight > 0 else { return view }
        let degreesPerPoint = verticalFOV(zoom: view.zoom) / viewHeight
        var result = view
        result.heading = normalizedHeading(view.heading - translation.x * degreesPerPoint)
        result.pitch = view.pitch + translation.y * degreesPerPoint
        return result
    }

    /// `THREE.Matrix4.makeRotationAxis` for an angle-axis vector (Rodrigues).
    static func angleAxisMatrix(_ v: SIMD3<Double>) -> simd_double3x3 {
        let angle = simd_length(v)
        guard angle > 0 else { return matrix_identity_double3x3 }
        let k = v / angle
        let c = cos(angle), s = sin(angle), t = 1 - c
        return simd_double3x3(rows: [
            SIMD3(t * k.x * k.x + c, t * k.x * k.y - s * k.z, t * k.x * k.z + s * k.y),
            SIMD3(t * k.x * k.y + s * k.z, t * k.y * k.y + c, t * k.y * k.z - s * k.x),
            SIMD3(t * k.x * k.z - s * k.y, t * k.y * k.z + s * k.x, t * k.z * k.z + c),
        ])
    }

    /// World-to-camera rotation for a camera facing a compass heading with the horizon level.
    static func levelRotation(heading: Double) -> simd_double3x3 {
        let h = heading * .pi / 180
        return simd_double3x3(rows: [
            SIMD3(cos(h), -sin(h), 0),
            SIMD3(0, 0, -1),
            SIMD3(sin(h), cos(h), 0),
        ])
    }
}
