import Foundation

/// The web's `lib/directions/route-track.ts`: distances along a saved route's line, points and stretches on it, and its
/// legs' edges placed on the whole line.
nonisolated enum RouteTrack {
    /// `turf.distance`'s earth radius, so distances match the web's to the metre.
    private static let earthRadius = 6_371_008.8

    static func meters(_ a: [Double], _ b: [Double]) -> Double {
        let rad = Double.pi / 180
        let dLat = (b[1] - a[1]) * rad, dLng = (b[0] - a[0]) * rad
        let h = pow(sin(dLat / 2), 2) + cos(a[1] * rad) * cos(b[1] * rad) * pow(sin(dLng / 2), 2)
        return 2 * earthRadius * atan2(sqrt(h), sqrt(1 - h))
    }

    /// Metres travelled to each vertex.
    static func cumulativeDistances(_ geometry: [[Double]]) -> [Double] {
        var travelled = 0.0
        return geometry.indices.map { i in
            if i > 0 { travelled += meters(geometry[i - 1], geometry[i]) }
            return travelled
        }
    }

    private static func vertexBefore(_ distances: [Double], _ distance: Double) -> Int {
        var lo = 0, hi = distances.count - 1
        while lo < hi {
            let mid = (lo + hi + 1) / 2
            if distances[mid] <= distance { lo = mid } else { hi = mid - 1 }
        }
        return lo
    }

    /// The point `distance` metres along the line, clamped to its ends.
    static func pointAlong(_ geometry: [[Double]], _ distances: [Double], _ distance: Double) -> [Double]? {
        guard !geometry.isEmpty else { return nil }
        let i = vertexBefore(distances, distance)
        let a = geometry[i]
        guard i + 1 < geometry.count else { return a }
        let b = geometry[i + 1]
        let span = distances[i + 1] - distances[i]
        let t = span > 0 ? min(1, max(0, (distance - distances[i]) / span)) : 0
        return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]
    }

    static func sliceAlong(_ geometry: [[Double]], _ distances: [Double], from: Double, to: Double) -> [[Double]] {
        guard let start = pointAlong(geometry, distances, from), let end = pointAlong(geometry, distances, to) else { return [] }
        let inner = geometry.indices.filter { distances[$0] > from && distances[$0] < to }.map { geometry[$0] }
        return [start] + inner + [end]
    }

    /// Where each leg starts on the joined line, and how its engine distances stretch onto it.
    private static func legSpans(_ segments: [JSONValue], _ distances: [Double]) -> [(offset: Double, scale: Double)] {
        guard !distances.isEmpty else { return segments.map { _ in (0, 1) } }
        var vertex = 0
        return segments.map { segment in
            let count = segment["geometry"]?.arrayValue?.count ?? 0
            let first = min(vertex, distances.count - 1)
            let last = min(max(vertex + count - 1, 0), distances.count - 1)
            vertex += count
            let measured = distances[last] - distances[first]
            let length = segment["distance"]?.numberValue ?? 0
            return (distances[first], length > 0 && measured > 0 ? measured / length : 1)
        }
    }

    /// Every leg's edges, by distance along the whole line.
    static func routeEdges(_ segments: [JSONValue], _ distances: [Double]) -> [RouteEdgeSegment] {
        let spans = legSpans(segments, distances)
        return segments.indices.flatMap { i in
            (segments[i]["edges"]?.arrayValue ?? []).compactMap(\.objectValue).map { raw in
                var edge = LegDetail.edge(raw)
                edge.startDistance = spans[i].offset + edge.startDistance * spans[i].scale
                edge.endDistance = spans[i].offset + edge.endDistance * spans[i].scale
                return edge
            }
        }
    }
}
