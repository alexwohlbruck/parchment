import Foundation

/// The plan view: looking straight down, the map flattens to an orthographic drawing.
/// MapLibre has no orthographic camera, so a very narrow field of view stands in for one.
nonisolated enum PlanView {
    /// Narrow enough to be indistinguishable from a true orthographic camera.
    static let orthoFOV = 0.5

    /// How close to flat still counts as top-down: below any pitch a user can perceive.
    private static let topDownEpsilon = 0.001
    /// The plan view's clip planes, as multiples of the camera's distance to the map: a thin slab around the map plane.
    private static let orthoNear = 0.5
    private static let orthoFar = 2.0
    /// The zoom at which MapLibre's globe has finished easing into a flat Mercator map.
    private static let globeFlattensAt = 12.0
    /// Below this the sphere's edge can be on screen and it reads as a disc.
    private static let sphereReadsAsObject = 6.0
    /// Degrees of pitch over which the plan-view roof outline fades out.
    private static let roofEdgeFadePitch = 8.0

    /// Whether the globe render path is in use.
    static func globeRendersAt(globeProjection: Bool, zoom: Double) -> Bool {
        globeProjection && zoom < globeFlattensAt
    }

    static func sphereVisibleAt(globeProjection: Bool, zoom: Double) -> Bool {
        globeProjection && zoom < sphereReadsAsObject
    }

    /// Flat on, on a flat map. Any pitch gets the perspective camera back; so does the globe.
    static func isTopDown(pitch: Double, globeRendering: Bool) -> Bool {
        !globeRendering && abs(pitch) < topDownEpsilon
    }

    /// Near and far planes for the plan view, closed in around the map from where the narrow field of view puts the camera.
    static func planClipPlanes(fov fovDegrees: Double, viewHeight: Double) -> (nearZ: Double, farZ: Double) {
        let fov = fovDegrees * .pi / 180
        let distance = viewHeight / 2 / tan(fov / 2)
        return (distance * orthoNear, distance * orthoFar)
    }

    /// The building footprint outline's opacity: full when flat on, gone by a few degrees of pitch. To two decimals.
    static func roofEdgeOpacity(pitch: Double) -> Double {
        ((1 - min(abs(pitch) / roofEdgeFadePitch, 1)) * 100).rounded() / 100
    }
}
