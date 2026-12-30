import Foundation

/// The web's `lib/guidance/reroute.ts` for walking, cycling and driving: where a replan starts, and the leg once the
/// fresh segment is spliced in.
public nonisolated enum Reroute {
    /// Start the new route where the traveller will be, so it doesn't open behind them.
    public static let leadSeconds = 8.0

    /// The modes the server can plan a replan for.
    public static func canReroute(_ mode: String) -> Bool { ["walking", "cycling", "driving"].contains(TravelMode.canonical(mode)) }

    public static func origin(_ position: Coordinates, heading: Double?, speed: Double?) -> Coordinates {
        guard let heading, let speed, speed >= 1 else { return position }
        return Geodesy.project(position, speedMps: speed, headingDeg: heading, seconds: leadSeconds)
    }

    /// Where a replan from a moving puck starts, and how it is moving.
    public static func puckOrigin(_ puck: PuckState) -> (position: Coordinates, heading: Double, speed: Double) {
        (origin(puck.position, heading: puck.bearing, speed: puck.speed), puck.bearing, puck.speed)
    }

    /// The leg after a reroute: the segment replaced by `fresh` (the server's segment object, merged over the old one),
    /// then whatever followed it.
    public static func splice(_ segments: [TimelineSegment], replaced: Int, fresh: [String: JSONValue]) -> [TimelineSegment] {
        guard segments.indices.contains(replaced) else { return segments }
        return [merge(segments[replaced], fresh)] + segments[(replaced + 1)...]
    }

    /// A segment with `fresh`'s fields over its own, less what was drawn from its old geometry.
    public static func merge(_ segment: TimelineSegment, _ fresh: [String: JSONValue]) -> TimelineSegment {
        var merged = segment
        merged.raw["structures"] = nil
        merged.raw["laneGeometry"] = nil
        merged.raw["lanePlan"] = nil
        merged.raw.merge(fresh) { _, new in new }
        if let mode = fresh["mode"]?.stringValue { merged.mode = mode }
        if let duration = fresh["duration"]?.numberValue { merged.duration = duration }
        if let distance = fresh["distance"]?.numberValue { merged.distance = distance }
        if fresh["geometry"]?.arrayValue != nil { merged.geometry = Coordinates.list(fresh["geometry"]) }
        return merged
    }

    /// The leg after switching to another transit plan at segment `from`: its segments, ending where the leg did.
    public static func adoptItinerary(_ segments: [TimelineSegment], from: Int, fresh: [TimelineSegment]) -> [TimelineSegment] {
        let legIndex = segments.indices.contains(from) ? segments[from].legIndex : fresh.first?.legIndex ?? 0
        let end = segments.last?.end
        return fresh.enumerated().map { i, segment in
            var adopted = segment
            adopted.legIndex = legIndex
            if i == fresh.count - 1 {
                adopted.end = end
                adopted.raw["end"] = end
            }
            return adopted
        }
    }

    /// A stop added mid-segment: this leg now ends there, and the rest of the segment follows as the next.
    public static func splitAtStop(_ segments: [TimelineSegment], index: Int, toStop: [String: JSONValue], fromStop: [String: JSONValue],
                            stop: AddedStop) -> (leg: [TimelineSegment], continuation: [TimelineSegment])? {
        guard segments.indices.contains(index) else { return nil }
        var leg = merge(segments[index], toStop)
        leg.end = stop.end
        return ([leg], [merge(segments[index], fromStop)] + segments[(index + 1)...])
    }

    /// The ride at `index` now ends at `lot`, and a walk takes over to where the leg was headed.
    public static func parkAndWalk(_ segments: [TimelineSegment], index: Int, toLot: [String: JSONValue], walk: [String: JSONValue],
                            lot: AddedStop) -> [TimelineSegment] {
        guard segments.indices.contains(index) else { return segments }
        let ride = segments[index]
        let next = segments.indices.contains(index + 1) ? segments[index + 1] : nil
        let walksOn = next?.mode == "walking"
        var parked = merge(ride, toLot)
        parked.end = lot.end
        let base = walksOn ? next! : TimelineSegment(id: ride.id + "-walk", legIndex: ride.legIndex, mode: "walking", vehicleType: "foot",
                                                      startTime: ride.endTime, endTime: ride.endTime, duration: 0, distance: 0,
                                                      end: ride.end, raw: ride.end.map { ["end": $0] } ?? [:])
        var walking = merge(base, walk)
        walking.mode = "walking"
        walking.vehicleType = "foot"
        // Keep a chosen parking handoff distinct from an unrelated mixed trip.
        walking.raw["walkFromParking"] = .bool(true)
        return [parked, walking] + segments[(index + (walksOn ? 2 : 1))...]
    }
}

nonisolated extension Reroute {
    /// The leg once the ride at `index` ends early at `ride`'s arrival stop and the closing walk follows `walk` from
    /// there; nil unless only that walk follows the ride.
    public static func alightEarly(_ segments: [TimelineSegment], index: Int, ride: TransitSegmentInput, walk: [String: JSONValue]) -> [TimelineSegment]? {
        guard segments.indices.contains(index), index + 2 == segments.count, segments[index + 1].mode == "walking",
              let exit = ride.arrivalStop
        else { return nil }
        var cut = segments[index]
        cut.ride(ride)
        cut.endRide(at: exit, plannedStops: segments[index].transitDetails?["stops"], geometry: ride.geometry, distance: ride.distance ?? cut.distance)
        var walking = merge(segments[index + 1], walk)
        walking.mode = "walking"
        walking.retime(start: cut.endTime, end: cut.endTime + walking.duration, duration: walking.duration, wait: nil)
        return Array(segments.prefix(index)) + [cut, walking]
    }
}

/// A place joined to the route mid-trip.
public nonisolated struct AddedStop: Equatable, Sendable {
    public var label: String?
    public var location: Coordinates

    public init(label: String? = nil, location: Coordinates) {
        self.label = label
        self.location = location
    }

    public var end: JSONValue {
        var end: [String: JSONValue] = ["location": .object(["lat": .number(location.lat), "lng": .number(location.lng)])]
        if let label { end["label"] = .string(label) }
        return .object(end)
    }
}
