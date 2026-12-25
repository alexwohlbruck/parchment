import Foundation
import ParchmentKit

/// The part of `route-path.ts`'s `pathFromTrip` a snapped canvas route keeps: the joined leg geometry and its totals.
nonisolated struct SnappedPath: Equatable, Sendable {
    var geometry: [[Double]]
    var distance: Double
    var duration: Double

    /// `backendMode`: the planner calls cycling biking.
    static func backendMode(_ mode: String) -> String { mode == "cycling" ? "biking" : mode }

    /// The leaf legs' points as `[lng, lat]`, joined without repeating a shared end; nil without two points.
    init?(trip: JSONValue) {
        func legs(_ segments: [JSONValue]) -> [JSONValue] {
            segments.flatMap { segment -> [JSONValue] in
                if let nested = segment["details"]?["multimodalSegments"]?.arrayValue { return legs(nested) }
                return [segment]
            }
        }
        let leaves = legs(trip["segments"]?.arrayValue ?? [])
        var geometry: [[Double]] = []
        for leg in leaves {
            let points = (leg["geometry"]?.arrayValue ?? []).compactMap { point -> [Double]? in
                guard let lat = point["lat"]?.numberValue, let lng = point["lng"]?.numberValue else { return nil }
                return [lng, lat]
            }
            geometry += geometry.last == points.first ? Array(points.dropFirst()) : points
        }
        guard geometry.count >= 2 else { return nil }
        self.geometry = geometry
        let stats = trip["tripStats"]
        distance = stats?["totalDistance"]?.numberValue ?? leaves.reduce(0) { $0 + ($1["distance"]?.numberValue ?? 0) }
        duration = stats?["totalDuration"]?.numberValue ?? leaves.reduce(0) { $0 + ($1["duration"]?.numberValue ?? 0) }
    }

    init(geometry: [[Double]], distance: Double, duration: Double) {
        self.geometry = geometry
        self.distance = distance
        self.duration = duration
    }

    /// The `routed` record a canvas route keeps.
    func routed(mode: String) -> JSONValue {
        .object(["geometry": .array(geometry.map { .array($0.map(JSONValue.number)) }), "mode": .string(mode),
                 "distance": .number(distance), "duration": .number(duration)])
    }

    /// `POST /directions/`'s body through `[lng, lat]` waypoints.
    static func request(_ waypoints: [[Double]], mode: String, id: String) -> JSONValue {
        let points = waypoints.enumerated().map { index, p -> JSONValue in
            let type = index == 0 ? "origin" : index == waypoints.count - 1 ? "destination" : "via"
            return ["location": ["lat": .number(p[1]), "lng": .number(p[0])], "type": .string(type), "label": ""]
        }
        return ["waypoints": .array(points), "selectedMode": .string(backendMode(mode)), "availableVehicles": [],
                "routingPreferences": [:], "requestId": .string(id)]
    }
}
