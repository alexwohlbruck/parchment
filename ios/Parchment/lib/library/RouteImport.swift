import Foundation
import ParchmentKit

/// The web's `route-import.ts`: a track from a GPX or KML file turned into the waypoints of a new route.
nonisolated enum RouteImport {
    /// Roads are found again between these, so a few points carry the shape.
    static let maxRoadPoints = 25
    /// Every point is a handle on the map; past this the line is unworkable to edit.
    static let maxTrackPoints = 120

    struct Track: Equatable, Sendable {
        var name: String
        /// `[lng, lat]` (or with elevation), in travel order.
        var positions: [[Double]]
    }

    /// The collection's first line, its parts joined; nil when it holds only points.
    static func track(_ collection: JSONValue, fallbackName: String) -> Track? {
        guard let first = collection["features"]?.arrayValue?.first(where: {
            ["LineString", "MultiLineString"].contains($0["geometry"]?["type"]?.stringValue)
        }), let geometry = first["geometry"] else { return nil }
        func line(_ value: JSONValue?) -> [[Double]] { (value?.arrayValue ?? []).map { $0.arrayValue?.compactMap(\.numberValue) ?? [] } }
        let parts = geometry["type"]?.stringValue == "LineString"
            ? [line(geometry["coordinates"])]
            : (geometry["coordinates"]?.arrayValue ?? []).map(line)
        var positions: [[Double]] = []
        for p in parts.joined() where p.count >= 2 {
            if let last = positions.last, last[0] == p[0], last[1] == p[1] { continue }
            positions.append(p)
        }
        guard positions.count >= 2 else { return nil }
        let name = first["properties"]?["name"]?.stringValue?.trimmingCharacters(in: .whitespacesAndNewlines)
        return Track(name: name?.isEmpty == false ? name! : fallbackName, positions: positions)
    }

    /// Douglas–Peucker over `[lng, lat]` as `simplify-js` does it with `highQuality` (no radial pre-pass).
    static func douglasPeucker(_ points: [[Double]], tolerance: Double) -> [[Double]] {
        guard points.count > 2 else { return points }
        let sqTolerance = tolerance * tolerance
        func sqSegmentDistance(_ p: [Double], _ a: [Double], _ b: [Double]) -> Double {
            var x = a[0], y = a[1]
            var dx = b[0] - x, dy = b[1] - y
            if dx != 0 || dy != 0 {
                let t = ((p[0] - x) * dx + (p[1] - y) * dy) / (dx * dx + dy * dy)
                if t > 1 { x = b[0]; y = b[1] } else if t > 0 { x += dx * t; y += dy * t }
            }
            dx = p[0] - x; dy = p[1] - y
            return dx * dx + dy * dy
        }
        var keep = [points[0]]
        func step(_ first: Int, _ last: Int) {
            var maxDistance = sqTolerance, index = -1
            for i in (first + 1)..<last {
                let d = sqSegmentDistance(points[i], points[first], points[last])
                if d > maxDistance { index = i; maxDistance = d }
            }
            guard index != -1 else { return }
            if index - first > 1 { step(first, index) }
            keep.append(points[index])
            if last - index > 1 { step(index, last) }
        }
        step(0, points.count - 1)
        keep.append(points[points.count - 1])
        return keep
    }

    /// At most `maxPoints` of the track's own points, keeping its first and last and the ones that hold its shape. The
    /// tolerance is searched, so a short track keeps its detail and a long one still fits.
    static func simplify(_ positions: [[Double]], maxPoints: Int) -> [[Double]] {
        guard positions.count > maxPoints else { return positions }
        let line = positions.map { [$0[0], $0[1]] }
        var low = 0.0, high = 0.01
        while douglasPeucker(line, tolerance: high).count > maxPoints, high < 10 { high *= 2 }
        var best = douglasPeucker(line, tolerance: high)
        for _ in 0..<30 {
            let mid = (low + high) / 2
            let kept = douglasPeucker(line, tolerance: mid)
            if kept.count > maxPoints {
                low = mid
            } else {
                high = mid
                best = kept
            }
        }
        return best
    }

    /// Waypoints re-routed along roads, or drawn as the track itself (every leg after the first point straight).
    static func waypoints(_ track: Track, followRoads: Bool) -> [RouteBody.Waypoint] {
        simplify(track.positions, maxPoints: followRoads ? maxRoadPoints : maxTrackPoints).enumerated().map { i, p in
            RouteBody.Waypoint(lat: p[1], lng: p[0], pathMode: followRoads || i == 0 ? nil : RouteWaypoints.straight)
        }
    }
}
