import ParchmentKit

/// Port of `web/src/lib/place/place-camera.ts` and `framePlace` in `views/place/Place.vue`.
nonisolated enum PlaceCamera {
    /// The zoom a point place opens at.
    static let pointZoom = 17.0
    /// The zoom for a place with neither a point nor bounds to fit.
    static let areaZoom = 16.0
    static let fitDuration = 1.2
    static let fitMaxZoom = 19.0

    enum Framing: Equatable {
        case fit(PlaceGeometry.Bounds, maxZoom: Double = PlaceCamera.fitMaxZoom, duration: Double = PlaceCamera.fitDuration)
        case fly(Coordinates, zoom: Double)
    }

    static func framing(_ geometry: PlaceGeometry) -> Framing {
        if let bounds = geometry.bounds, geometry.type != .point { return .fit(bounds) }
        return .fly(geometry.center, zoom: geometry.type == .point ? pointZoom : areaZoom)
    }

    /// `t × (2 − t)`.
    static func easeOutQuad(_ t: Double) -> Double { t * (2 - t) }
}
