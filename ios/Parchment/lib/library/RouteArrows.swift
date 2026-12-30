import Foundation
import ParchmentKit

/// The direction symbols along a route line (`buildSymbolFeatures` in `route-builder-layer.ts`): one-way legs get
/// chevrons; a leg the route retraces gets one two-headed arrow, drawn once, so opposing chevrons never cross.
nonisolated enum RouteArrows {
    struct Piece: Equatable, Sendable {
        var coordinates: [[Double]]
        var bidirectional: Bool
    }

    static let chevronImage = "route-builder-chevron"
    static let bidirectionalImage = "route-builder-bidir"
    static let spacing = 85.0
    /// Lucide `chevron-right` and `move-horizontal`, on a 24-unit grid.
    static let chevronPaths: [[CGPoint]] = [[.init(x: 9, y: 18), .init(x: 15, y: 12), .init(x: 9, y: 6)]]
    static let bidirectionalPaths: [[CGPoint]] = [
        [.init(x: 2, y: 12), .init(x: 22, y: 12)],
        [.init(x: 18, y: 8), .init(x: 22, y: 12), .init(x: 18, y: 16)],
        [.init(x: 6, y: 8), .init(x: 2, y: 12), .init(x: 6, y: 16)],
    ]

    /// Per-leg pieces when there's a leg per pair of points, else one one-way piece over the whole line.
    static func pieces(legs: [[[Double]]], waypoints: [RouteBody.Waypoint], geometry: [[Double]]) -> [Piece] {
        guard !legs.isEmpty, legs.count == waypoints.count - 1 else {
            return geometry.count > 1 ? [Piece(coordinates: geometry, bidirectional: false)] : []
        }
        let keys = legs.indices.map { edgeKey(waypoints[$0], waypoints[$0 + 1]) }
        let counts = Dictionary(keys.map { ($0, 1) }, uniquingKeysWith: +)
        var seen: Set<String> = []
        return legs.indices.compactMap { index in
            let bidirectional = counts[keys[index], default: 0] > 1
            if bidirectional {
                guard seen.insert(keys[index]).inserted else { return nil }
            }
            return Piece(coordinates: legs[index], bidirectional: bidirectional)
        }
    }

    /// The same key for a leg either way round.
    static func edgeKey(_ a: RouteBody.Waypoint, _ b: RouteBody.Waypoint) -> String {
        let ka = String(format: "%.5f,%.5f", a.lat, a.lng)
        let kb = String(format: "%.5f,%.5f", b.lat, b.lng)
        return ka < kb ? "\(ka)|\(kb)" : "\(kb)|\(ka)"
    }

    /// Each leg's line from a path's segments, `[lng, lat]` pairs.
    static func legs(_ segments: [JSONValue]) -> [[[Double]]] {
        segments.map { ($0["geometry"]?.arrayValue ?? []).map { $0.arrayValue?.compactMap(\.numberValue) ?? [] } }
    }
}
