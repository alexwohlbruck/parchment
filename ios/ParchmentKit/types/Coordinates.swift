import Foundation

public nonisolated struct Coordinates: Codable, Sendable, Equatable {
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
}
