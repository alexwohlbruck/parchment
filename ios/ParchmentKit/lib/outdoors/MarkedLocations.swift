import Foundation

/// A place marked on the watch map by touch and hold (31n). It crosses to the phone as `addMarkedLocation` and is only
/// ever saved into the private *Marked locations* collection.
public nonisolated struct MarkedLocation: Codable, Hashable, Sendable, Identifiable {
    public var id: String
    public var lat: Double
    public var lng: Double
    /// Metres, from the barometer when it had a reading.
    public var elevation: Double?
    /// Milliseconds since 1970.
    public var createdAt: Int64

    public init(id: String, lat: Double, lng: Double, elevation: Double? = nil, createdAt: Int64) {
        self.id = id
        self.lat = lat
        self.lng = lng
        self.elevation = elevation
        self.createdAt = createdAt
    }

    public var coordinates: Coordinates { Coordinates(lat: lat, lng: lng) }
}

public nonisolated enum MarkedLocations {
    public static let limit = 50

    /// Newest first; past the limit the oldest go.
    public static func adding(_ location: MarkedLocation, to list: [MarkedLocation]) -> [MarkedLocation] {
        Array(([location] + list.filter { $0.id != location.id }).prefix(limit))
    }

    /// *40.7128° N, 74.0060° W*.
    public static func coordinateText(_ point: Coordinates) -> String {
        let lat = String(format: "%.4f° %@", abs(point.lat), point.lat >= 0 ? "N" : "S")
        let lng = String(format: "%.4f° %@", abs(point.lng), point.lng >= 0 ? "E" : "W")
        return "\(lat), \(lng)"
    }
}
