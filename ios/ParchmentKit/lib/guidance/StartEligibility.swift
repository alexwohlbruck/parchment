import Foundation

// The web's `lib/guidance/start-eligibility.ts`: whether a trip can be navigated from where the traveller is, or only
// previewed. Any part of the route counts, not just its start: joining a route midway is fine.

public nonisolated enum StartEligibility: String, Equatable, Sendable {
    case navigate, preview, unknown
}

public nonisolated struct PositionFix: Equatable, Sendable {
    public var position: Coordinates
    /// Metres, 1σ.
    public var accuracy: Double
    /// Epoch ms the fix was taken.
    public var atMs: Double

    public init(position: Coordinates, accuracy: Double, atMs: Double) {
        self.position = position
        self.accuracy = accuracy
        self.atMs = atMs
    }
}

/// A segment as eligibility reads it.
public nonisolated struct RouteSegment: Equatable, Sendable {
    public var mode: String
    public var geometry: [Coordinates] = []
}

/// What guidance does with a first fix: follow, plan a way onto the route, or wait.
public nonisolated enum JoinPlan: Equatable, Sendable {
    case onRoute
    case join(segmentIndex: Int)
    case away(distance: Double)
}

public nonisolated enum StartCorridor {
    public static let meters: [String: Double] = ["walking": 75, "cycling": 100, "driving": 150, "transit": 150]
    /// Poor accuracy widens the corridor, but only this far.
    private static let maxAccuracyAllowance = 100.0
    public static let staleFixMs = 2.0 * 60_000
    /// Beyond this, guidance won't plan a way onto the route.
    public static let joinMaxMeters = 5_000.0
    private static let joinableModes: Set<String> = ["walking", "cycling", "biking", "driving"]

    public static func width(mode: String, accuracy: Double) -> Double {
        (meters[TravelMode.canonical(mode)] ?? meters["driving"]!) + min(max(0, accuracy), maxAccuracyAllowance)
    }

    /// The segment passing closest to `position`, and how far it is.
    public static func nearestSegment(_ segments: [RouteSegment], _ position: Coordinates) -> (index: Int, distance: Double)? {
        var best: (index: Int, distance: Double)?
        for (index, segment) in segments.enumerated() where !segment.geometry.isEmpty {
            let distance = GeoLine.distanceToLine(segment.geometry.map { [$0.lng, $0.lat] }, lat: position.lat, lng: position.lng)
            if best == nil || distance < best!.distance { best = (index, distance) }
        }
        return best
    }

    /// Within the corridor of any segment, each sized for its own mode.
    private static func within(_ segments: [RouteSegment], _ position: Coordinates, accuracy: Double) -> Bool {
        segments.contains { segment in
            nearestSegment([segment], position).map { $0.distance <= width(mode: segment.mode, accuracy: accuracy) } ?? false
        }
    }

    public static func eligibility(_ segments: [RouteSegment], fix: PositionFix?, nowMs: Double) -> StartEligibility {
        guard let fix, nowMs - fix.atMs <= staleFixMs else { return .unknown }
        guard segments.contains(where: { !$0.geometry.isEmpty }) else { return .unknown }
        return within(segments, fix.position, accuracy: fix.accuracy) ? .navigate : .preview
    }

    public static func joinPlan(_ segments: [RouteSegment], position: Coordinates, accuracy: Double) -> JoinPlan {
        if within(segments, position, accuracy: accuracy) { return .onRoute }
        guard let near = nearestSegment(segments, position) else { return .onRoute }
        let joinable = joinableModes.contains(segments[near.index].mode) && near.distance <= joinMaxMeters
        return joinable ? .join(segmentIndex: near.index) : .away(distance: near.distance)
    }
}

nonisolated extension RouteSegment {
    public init(_ segment: TimelineSegment) {
        self.init(mode: segment.mode, geometry: segment.geometry)
    }
}
