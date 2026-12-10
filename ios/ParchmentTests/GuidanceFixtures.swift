import Foundation
import Testing
#if canImport(Parchment)
@testable import Parchment
@testable import ParchmentKit
#else
@testable import GuidanceCore
#endif

/// The web's `test/fixtures/guidance/nav-routes.ts`.
enum GuidanceFixtures {
    static let origin = Coordinates(lat: 35.2271, lng: -80.8431)

    /// A polyline walked from `origin` as (bearing, metres) legs, one vertex per 10 m step.
    static func polyline(_ legs: [(bearing: Double, meters: Double)], from start: Coordinates = origin) -> [Coordinates] {
        var points = [start]
        var cursor = start
        for (bearing, meters) in legs {
            let steps = max(1, Int((meters / 10).rounded()))
            for _ in 0..<steps {
                cursor = Geodesy.project(cursor, speedMps: meters / Double(steps), headingDeg: bearing, seconds: 1)
                points.append(cursor)
            }
        }
        return points
    }

    static func instruction(_ type: String, _ coordinate: Coordinates, modifier: String? = nil, text: String = "", distance: Double = 0,
                            duration: Double = 0, streetName: String? = nil) -> NavInstruction {
        NavInstruction(type: type, text: text, coordinate: coordinate, distance: distance, duration: duration, streetName: streetName, modifier: modifier)
    }

    /// 600 m north, right turn, 400 m east, left turn, 500 m north.
    static func cityDrive() -> NavSegmentInput {
        let geometry = polyline([(0, 600), (90, 400), (0, 500)])
        return NavSegmentInput(
            mode: "driving",
            geometry: geometry,
            instructions: [
                instruction("start", geometry[0], text: "Head north", distance: 600, duration: 60),
                instruction("turn", geometry[60], modifier: "right", text: "Turn right", distance: 400, duration: 40),
                instruction("turn", geometry[100], modifier: "left", text: "Turn left", distance: 500, duration: 50),
                instruction("destination", geometry[150], text: "Arrive"),
            ],
            edgeSegments: [NavEdge(startDistance: 0, endDistance: 1500, speedLimit: 50)]
        )
    }

    /// North up Rogers Avenue, crossing a side street at each of `at`, then right onto Bedford Avenue at 1000 m.
    static func gridWalk(_ at: [(s: Double, name: String)]) -> NavRoute {
        let line = polyline([(0, 1000), (90, 200)])
        return NavRoute([NavSegmentInput(
            mode: "walking",
            geometry: line,
            instructions: [
                instruction("start", line[0], distance: 1000, duration: 700, streetName: "Rogers Avenue"),
                instruction("turn", line[100], modifier: "right", distance: 200, duration: 140, streetName: "Bedford Avenue"),
                instruction("destination", line[line.count - 1]),
            ],
            edgeSegments: at.map {
                NavEdge(startDistance: $0.s, endDistance: $0.s + 12, roadClass: "footway", crossing: "traffic_signals", crossingName: $0.name)
            }
        )])
    }

    /// A planner segment as the app holds it, with the given planner fields in `raw`.
    static func segment(_ mode: String, geometry: [Coordinates] = [], legIndex: Int = 0, distance: Double = 0, duration: Double = 0,
                        ownership: String = "personal", raw: [String: JSONValue] = [:]) -> TimelineSegment {
        TimelineSegment(id: UUID().uuidString, legIndex: legIndex, mode: mode, vehicleType: mode, startTime: Date(timeIntervalSince1970: 0),
                        endTime: Date(timeIntervalSince1970: duration), duration: duration, distance: distance, geometry: geometry,
                        ownership: ownership, raw: raw)
    }

    static func trip(_ segments: [TimelineSegment]) -> TripOption {
        TripOption(id: "trip", mode: "multi", vehicleType: "multi", totalDuration: 0, totalDistance: 0, segments: segments,
                   startTime: Date(timeIntervalSince1970: 0), endTime: Date(timeIntervalSince1970: 0), isRecommended: false, rank: 0)
    }
}

/// `#expect` for a condition that mutates its subject, which the macro can't capture.
func check(_ condition: Bool, sourceLocation: SourceLocation = #_sourceLocation) {
    #expect(condition, sourceLocation: sourceLocation)
}
