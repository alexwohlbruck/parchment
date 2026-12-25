import Foundation
import ParchmentKit

/// The server's `lib/directions/route-path.ts`: a planned trip reduced to the path a saved route keeps.
nonisolated struct TripPath: Equatable, Sendable {
    struct Stats: Equatable, Sendable {
        var distance: Double
        var duration: Double
        var elevationGain: Double?
        var elevationLoss: Double?

        var json: JSONValue {
            var object: [String: JSONValue] = ["distance": .number(distance), "duration": .number(duration)]
            if let elevationGain { object["elevationGain"] = .number(elevationGain) }
            if let elevationLoss { object["elevationLoss"] = .number(elevationLoss) }
            return .object(object)
        }
    }

    /// `[lng, lat]` pairs.
    var geometry: [[Double]]
    /// Per-vertex metres aligned to `geometry`, when the engine returned any.
    var elevation: [Double]?
    /// `RouteSegment`s as the server's JSON: `{ mode, geometry, distance, duration, edges?, cues? }`.
    var segments: [JSONValue]
    var stats: Stats

    private static let edgeFields = ["surface", "roadClass", "averageSlope", "maxSlope", "bikeSuitability", "bikePriority", "bikeFacility", "getOffBike"]

    private static func round(_ value: Double, _ places: Double) -> Double {
        let scale = pow(10, places)
        return (value * scale).rounded() / scale
    }

    /// The leaf legs that carry geometry; multimodal segments nest theirs under `details`.
    private static func leaves(_ segments: [JSONValue]) -> [JSONValue] {
        segments.flatMap { segment -> [JSONValue] in
            if let nested = segment["details"]?["multimodalSegments"]?.arrayValue { return leaves(nested) }
            return [segment]
        }
    }

    /// The edge attributes a route keeps, with neighbours that read the same merged into one stretch.
    static func compactEdges(_ segments: [JSONValue]) -> [JSONValue] {
        var edges: [[String: JSONValue]] = []
        for segment in segments {
            var edge: [String: JSONValue] = [
                "startDistance": .number(round(segment["startDistance"]?.numberValue ?? 0, 1)),
                "endDistance": .number(round(segment["endDistance"]?.numberValue ?? 0, 1)),
            ]
            for field in edgeFields {
                guard let value = segment[field], value != .null else { continue }
                edge[field] = value.numberValue.map { .number(round($0, 1)) } ?? value
            }
            if var last = edges.last, edgeFields.allSatisfy({ last[$0] == edge[$0] }),
               (last["endDistance"]?.numberValue ?? 0) >= (edge["startDistance"]?.numberValue ?? 0) {
                last["endDistance"] = edge["endDistance"]
                edges[edges.count - 1] = last
            } else {
                edges.append(edge)
            }
        }
        return edges.map(JSONValue.object)
    }

    /// Each instruction placed at its distance from the leg's start; an instruction's `distance` runs to the next one.
    static func cues(_ instructions: [JSONValue]) -> [JSONValue] {
        var travelled = 0.0
        return instructions.map { instruction in
            var cue: [String: JSONValue] = [
                "type": instruction["type"] ?? .null,
                "text": instruction["text"] ?? .null,
                "coordinate": .array([.number(instruction["coordinate"]?["lng"]?.numberValue ?? 0),
                                      .number(instruction["coordinate"]?["lat"]?.numberValue ?? 0)]),
                "startDistance": .number(round(travelled, 1)),
            ]
            if let modifier = instruction["modifier"]?.stringValue, !modifier.isEmpty { cue["modifier"] = .string(modifier) }
            if let exit = instruction["exitNumber"], exit != .null { cue["exitNumber"] = exit }
            if let street = instruction["streetName"]?.stringValue, !street.isEmpty { cue["streetName"] = .string(street) }
            travelled += instruction["distance"]?.numberValue ?? 0
            return .object(cue)
        }
    }

    /// `pathFromTrip`.
    init(trip: JSONValue) {
        let top = trip["segments"]?.arrayValue ?? []
        var geometry: [[Double]] = []
        var elevation: [Double?] = []
        var segments: [JSONValue] = []
        for leg in Self.leaves(top) {
            let points = leg["geometry"]?.arrayValue ?? []
            let coordinates = points.map { [$0["lng"]?.numberValue ?? 0, $0["lat"]?.numberValue ?? 0] }
            geometry += coordinates
            elevation += points.map { $0["elevation"]?.numberValue }
            var segment: [String: JSONValue] = [
                "mode": leg["mode"] ?? .string(""),
                "geometry": .array(coordinates.map { .array($0.map(JSONValue.number)) }),
                "distance": .number(leg["distance"]?.numberValue ?? 0),
                "duration": .number(leg["duration"]?.numberValue ?? 0),
            ]
            if let edges = leg["edgeSegments"]?.arrayValue, !edges.isEmpty { segment["edges"] = .array(Self.compactEdges(edges)) }
            if let instructions = leg["instructions"]?.arrayValue, !instructions.isEmpty { segment["cues"] = .array(Self.cues(instructions)) }
            segments.append(.object(segment))
        }
        func sum(_ field: String) -> Double { top.reduce(0) { $0 + ($1[field]?.numberValue ?? 0) } }
        let gain = sum("totalElevationGain"), loss = sum("totalElevationLoss")
        self.geometry = geometry
        self.elevation = elevation.contains { $0 != nil } ? elevation.map { $0 ?? 0 } : nil
        self.segments = segments
        stats = Stats(distance: trip["tripStats"]?["totalDistance"]?.numberValue ?? 0,
                      duration: trip["tripStats"]?["totalDuration"]?.numberValue ?? 0,
                      elevationGain: gain == 0 ? nil : gain, elevationLoss: loss == 0 ? nil : loss)
    }

    init(geometry: [[Double]], elevation: [Double]? = nil, segments: [JSONValue], stats: Stats) {
        self.geometry = geometry
        self.elevation = elevation
        self.segments = segments
        self.stats = stats
    }
}
