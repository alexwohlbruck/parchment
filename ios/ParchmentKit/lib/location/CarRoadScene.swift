import Foundation

/// Nearby road lines and optional travel-oriented lane centres already in the car map's tile cache.
public nonisolated struct CarRoadScene: Sendable {
    public let roads: [Road]
    let lanes: [Lane]

    struct Lane: Sendable {
        let group: String
        let number: Int
        let width: Double
        let turnOnly: Bool
        let points: [Coordinates]
    }

    public static func bounds(around at: Coordinates) -> [Double] {
        [at.lng - 0.0035, at.lat - 0.0025, at.lng + 0.0035, at.lat + 0.0025]
    }

    public init(around at: Coordinates, streets: String, motorLanes: String) {
        let bounds = Self.bounds(around: at)
        var nearby: [Road] = []
        var centers: [Lane] = []
        Self.lines(streets, bounds: bounds, complete: false) { tags, points in
            guard let kind = tags["class"] as? String, kind != "busway",
                  Road.isDrivable(roadClass: kind, service: tags["service"] as? String),
                  !["no", "private"].contains(tags["access"] as? String ?? "") else { return }
            let one = (tags["oneway"] as? NSNumber)?.intValue ?? Int(tags["oneway"] as? String ?? "0")
            guard let one, (-1...1).contains(one) else { return }
            nearby.append(Road(points: points, oneway: one))
        }
        Self.lines(motorLanes, bounds: bounds, complete: true) { tags, points in
            guard let group = tags["group"] as? String, !group.isEmpty,
                  let number = tags["lane"] as? Int, (0..<32).contains(number),
                  let width = tags["width"] as? Double, (1.5...6).contains(width),
                  let turn = tags["turnOnly"] as? Bool else { return }
            centers.append(Lane(group: group, number: number, width: width, turnOnly: turn, points: points))
        }
        roads = nearby
        lanes = centers
    }

    // A truncated lane set might omit the through lane or another road at a fork.
    private static func lines(_ json: String, bounds: [Double], complete: Bool,
                              accept: ([String: Any], [Coordinates]) -> Void) {
        guard !json.isEmpty, json.utf8.count <= 8_388_608,
              let root = try? JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any],
              !complete || root["more"] as? Bool != true,
              let features = root["features"] as? [[String: Any]] else { return }
        for feature in features {
            guard let tags = feature["properties"] as? [String: Any],
                  let geometry = feature["geometry"] as? [String: Any] else { continue }
            let lines: [[[Double]]]
            switch geometry["type"] as? String {
            case "LineString": guard let line = geometry["coordinates"] as? [[Double]] else { continue }; lines = [line]
            case "MultiLineString": lines = geometry["coordinates"] as? [[[Double]]] ?? []
            default: continue
            }
            for line in lines where line.count >= 2 {
                guard line.allSatisfy({ $0.count >= 2 && (-180...180).contains($0[0]) && (-90...90).contains($0[1]) }),
                      zip(line, line.dropFirst()).contains(where: { a, b in
                          max(a[0], b[0]) >= bounds[0] && min(a[0], b[0]) <= bounds[2] &&
                          max(a[1], b[1]) >= bounds[1] && min(a[1], b[1]) <= bounds[3]
                      }) else { continue }
                accept(tags, line.map { Coordinates(lat: $0[1], lng: $0[0]) })
            }
        }
    }
}
