import Foundation

nonisolated struct MapCamera: Equatable, Sendable {
    var latitude: Double
    var longitude: Double
    var zoom: Double
    var bearing: Double = 0
    var pitch: Double = 0

    /// The web map store's first camera, over the Atlantic.
    static let `default` = MapCamera(latitude: 21.851187958608364, longitude: -44.808291513887866, zoom: 2)

    /// The web's `MAX_PITCH`; the engine stops at 60 unless told otherwise.
    static let maxPitch = 85.0

    /// The web's `TILT_EPSILON_DEG`: less bearing or pitch than this reads as north-up and flat.
    static let tiltEpsilon = 0.5

    static func isRotated(bearing: Double) -> Bool { abs(remainder(bearing, 360)) > tiltEpsilon }

    static func isRotatedOrPitched(bearing: Double, pitch: Double) -> Bool {
        isRotated(bearing: bearing) || abs(pitch) > tiltEpsilon
    }

    /// The engine reports a hair west of north as 359.9°, so this rounds it to exactly 0.
    static func settledBearing(_ bearing: Double) -> Double { isRotated(bearing: bearing) ? bearing : 0 }

    static func settledPitch(_ pitch: Double) -> Double { abs(pitch) > tiltEpsilon ? pitch : 0 }

    /// The bearing in [0, 360): the engine keeps its current heading when given a negative one.
    static func engineHeading(_ bearing: Double) -> Double { GridOrientation.normalized(bearing) }

    /// `lat,lng,zoom[,bearing,pitch]`, or nil for anything else.
    init?(argument: String) {
        let parts = argument.split(separator: ",", omittingEmptySubsequences: false)
        let values = parts.compactMap { Double($0.trimmingCharacters(in: .whitespaces)) }
        guard [3, 5].contains(parts.count), values.count == parts.count else { return nil }
        self.init(latitude: values[0], longitude: values[1], zoom: values[2])
        if values.count == 5 {
            bearing = values[3]
            pitch = values[4]
        }
    }

    init(latitude: Double, longitude: Double, zoom: Double, bearing: Double = 0, pitch: Double = 0) {
        self.latitude = latitude
        self.longitude = longitude
        self.zoom = zoom
        self.bearing = bearing
        self.pitch = pitch
    }
}

/// Stored as the web's `map-camera`: `{ center: [lng, lat], zoom, bearing, pitch }`.
extension MapCamera: Codable {
    private enum CodingKeys: String, CodingKey { case center, zoom, bearing, pitch }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let center = try container.decode([Double].self, forKey: .center)
        guard center.count == 2 else {
            throw DecodingError.dataCorruptedError(forKey: .center, in: container, debugDescription: "Expected [lng, lat]")
        }
        self.init(
            latitude: center[1], longitude: center[0], zoom: try container.decode(Double.self, forKey: .zoom),
            bearing: try container.decodeIfPresent(Double.self, forKey: .bearing) ?? 0,
            pitch: try container.decodeIfPresent(Double.self, forKey: .pitch) ?? 0
        )
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode([longitude, latitude], forKey: .center)
        try container.encode(zoom, forKey: .zoom)
        try container.encode(bearing, forKey: .bearing)
        try container.encode(pitch, forKey: .pitch)
    }
}
