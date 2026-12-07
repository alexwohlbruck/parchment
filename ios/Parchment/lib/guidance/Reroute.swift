import Foundation

/// The web's `lib/guidance/reroute.ts` for walking, cycling and driving: where a replan starts, and the leg once the
/// fresh segment is spliced in.
nonisolated enum Reroute {
    /// Start the new route where the traveller will be, so it doesn't open behind them.
    static let leadSeconds = 8.0

    static func origin(_ position: Coordinates, heading: Double?, speed: Double?) -> Coordinates {
        guard let heading, let speed, speed >= 1 else { return position }
        return Geodesy.project(position, speedMps: speed, headingDeg: heading, seconds: leadSeconds)
    }

    /// Where a replan from a moving puck starts, and how it is moving.
    static func puckOrigin(_ puck: PuckState) -> (position: Coordinates, heading: Double, speed: Double) {
        (origin(puck.position, heading: puck.bearing, speed: puck.speed), puck.bearing, puck.speed)
    }

    /// The leg after a reroute: the segment replaced by `fresh` (the server's segment object, merged over the old one),
    /// then whatever followed it.
    static func splice(_ segments: [TimelineSegment], replaced: Int, fresh: [String: JSONValue]) -> [TimelineSegment] {
        guard segments.indices.contains(replaced) else { return segments }
        return [merge(segments[replaced], fresh)] + segments[(replaced + 1)...]
    }

    /// A segment with `fresh`'s fields over its own, less what was drawn from its old geometry.
    static func merge(_ segment: TimelineSegment, _ fresh: [String: JSONValue]) -> TimelineSegment {
        var merged = segment
        merged.raw["laneGeometry"] = nil
        merged.raw["lanePlan"] = nil
        merged.raw.merge(fresh) { _, new in new }
        if let mode = fresh["mode"]?.stringValue { merged.mode = mode }
        if let duration = fresh["duration"]?.numberValue { merged.duration = duration }
        if let distance = fresh["distance"]?.numberValue { merged.distance = distance }
        if let geometry = fresh["geometry"]?.arrayValue {
            merged.geometry = geometry.compactMap { point in
                guard let lat = point["lat"]?.numberValue, let lng = point["lng"]?.numberValue else { return nil }
                return Coordinates(lat: lat, lng: lng)
            }
        }
        return merged
    }
}
