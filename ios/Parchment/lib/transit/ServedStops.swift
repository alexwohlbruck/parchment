import ParchmentKit
/// `served-stops.ts`: the stops on the path a line is running now, from its stops' boards and its agency's alerts.
nonisolated enum ServedStops {
    typealias Stop = TransitRouteDetail.Stop

    /// Stops an in-effect alert adds to the line's path or takes off it, as the feed named them (station or platform).
    struct Overrides: Equatable, Sendable {
        var serves: Set<String> = []
        var skips: Set<String> = []

        var isEmpty: Bool { serves.isEmpty && skips.isEmpty }
    }

    /// How far a stop may sit from the shape and still be on the line's own track.
    static let ownTrackMeters = 300.0

    /// Metres from each stop to the shape; empty without a shape, so every stop passes.
    static func shapeDistances(_ stops: [Stop], coordinates: [[Double]]?) -> [String: Double] {
        guard let coordinates, coordinates.count >= 2 else { return [:] }
        return Dictionary(stops.map { ($0.stopId, GeoLine.distanceToLine(coordinates, lat: $0.lat, lng: $0.lng)) }) { a, _ in a }
    }

    private static func onOwnTrack(_ stop: Stop, _ distances: [String: Double]) -> Bool {
        distances[stop.stopId].map { $0 <= ownTrackMeters } ?? true
    }

    private static func named(_ set: Set<String>, _ stop: Stop) -> Bool {
        set.contains(stop.stopId) || stop.parentStation.map(set.contains) == true
    }

    /// `servedRouteStops`. A stop drops only when its board was read and doesn't name the line. An alert's serve adds a
    /// stop on the line's own track between stops the boards confirm; its skip removes one anywhere. Nothing left is
    /// the whole line.
    static func served(_ stops: [Stop], routeId: String?, overrides: Overrides, boardsRead: Set<String>,
                       runningAt: [String: Set<String>], shapeDistance: [String: Double]) -> [Stop] {
        guard let routeId, !(boardsRead.isEmpty && overrides.isEmpty) else { return stops }
        let boardServes = { (s: Stop) in boardsRead.contains(s.stopId) && runningAt[s.stopId]?.contains(routeId) == true }
        var first = stops.firstIndex(where: boardServes) ?? -1
        var last = stops.lastIndex(where: boardServes) ?? -1
        if first < 0 { (first, last) = (0, stops.count - 1) }
        let onPath = stops.enumerated().filter { index, stop in
            if named(overrides.skips, stop) { return false }
            if named(overrides.serves, stop), index >= first, index <= last, onOwnTrack(stop, shapeDistance) { return true }
            return !boardsRead.contains(stop.stopId) || (runningAt[stop.stopId]?.contains(routeId) ?? true)
        }.map(\.element)
        return onPath.isEmpty ? stops : onPath
    }

    /// `runningAtStops`: each read board's lines less those a skip alert names at the stop or its parent.
    static func runningAt(_ raw: [String: Set<String>], stops: [Stop], skips: [String: Set<String>]) -> [String: Set<String>] {
        guard !skips.isEmpty, !raw.isEmpty else { return raw }
        let parents = Dictionary(stops.map { ($0.stopId, $0.parentStation) }) { a, _ in a }
        return raw.reduce(into: [:]) { out, entry in
            let skipped = (skips[entry.key] ?? []).union((parents[entry.key] ?? nil).flatMap { skips[$0] } ?? [])
            out[entry.key] = entry.value.subtracting(skipped)
        }
    }

    /// `runningSlice`: the shape cut to the span between the served stops' two ends, nil when there is nothing to cut.
    static func runningSlice(_ coordinates: [[Double]]?, served: [Stop]) -> [[Double]]? {
        guard let coordinates, coordinates.count >= 2, served.count >= 2,
              let lo = served.min(by: { $0.distanceAlongRoute < $1.distanceAlongRoute }),
              let hi = served.max(by: { $0.distanceAlongRoute < $1.distanceAlongRoute })
        else { return nil }
        let a = GeoLine.projectAlong(coordinates, lat: lo.lat, lng: lo.lng)
        let b = GeoLine.projectAlong(coordinates, lat: hi.lat, lng: hi.lng)
        let sliced = GeoLine.slice(coordinates, from: min(a, b), to: max(a, b))
        return sliced.count >= 2 ? sliced : nil
    }
}
