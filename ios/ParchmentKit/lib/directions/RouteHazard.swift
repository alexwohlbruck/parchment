import Foundation

public nonisolated struct RouteHazard: Equatable, Sendable {
    public var kind: String
    /// `low`, `medium` or `high`.
    public var severity: String
    public var startDistance: Double
    public var endDistance: Double?
    public var coordinate: Coordinates?
}

nonisolated extension RouteHazard {
    public init?(json o: [String: JSONValue]) {
        guard let kind = o["kind"]?.stringValue?.nilIfEmpty else { return nil }
        let coordinate = o["coordinate"].flatMap { c in
            c["lat"]?.numberValue.flatMap { lat in c["lng"]?.numberValue.map { Coordinates(lat: lat, lng: $0) } }
        }
        self.init(kind: kind, severity: o["severity"]?.stringValue?.nilIfEmpty ?? "medium", startDistance: o["startDistance"]?.numberValue ?? 0,
                  endDistance: o["endDistance"]?.numberValue, coordinate: coordinate)
    }
}
