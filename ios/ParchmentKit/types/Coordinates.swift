import Foundation

public nonisolated struct Coordinates: Codable, Sendable, Hashable {
    public var lat: Double
    public var lng: Double

    public init(lat: Double, lng: Double) {
        self.lat = lat
        self.lng = lng
    }

    /// "35.22710, -80.84310": a point with no name, to about a metre.
    public static func label(_ point: Coordinates) -> String {
        String(format: "%.5f, %.5f", point.lat, point.lng)
    }

    /// Great-circle metres to another point.
    public func meters(to other: Coordinates) -> Double {
        let rad = Double.pi / 180
        let dLat = (other.lat - lat) * rad, dLng = (other.lng - lng) * rad
        let a = sin(dLat / 2) * sin(dLat / 2) + cos(lat * rad) * cos(other.lat * rad) * sin(dLng / 2) * sin(dLng / 2)
        return 6_371_000 * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /// The planner's `[{ lat, lng }]` line; points missing either are dropped.
    public static func list(_ value: JSONValue?) -> [Coordinates] {
        (value?.arrayValue ?? []).compactMap { point in
            guard let lat = point["lat"]?.numberValue, let lng = point["lng"]?.numberValue else { return nil }
            return Coordinates(lat: lat, lng: lng)
        }
    }
}
