import Foundation
import ParchmentKit

// The web's `lib/guidance/alternatives.ts`: whether another way to finish the segment is worth offering mid-trip.

/// The server's `lib/directions/route-metrics.ts` `RouteMetrics`.
nonisolated struct RouteMetrics: Codable, Equatable, Sendable {
    var duration: Double
    var distance: Double
    var turns: Int
    var protectedShare: Double
    var majorRoadShare: Double
    var crossings: Int
    var via: String?
}

nonisolated struct AlternativeCandidate<Route: Sendable>: Sendable {
    var route: Route
    var metrics: RouteMetrics
    /// Share of the candidate that runs along the route being followed.
    var overlap: Double
}

nonisolated enum OfferReason: String, Equatable, Sendable {
    case faster, `protected`, quieter
}

nonisolated struct AlternativeOffer<Route: Sendable>: Sendable {
    var route: Route
    var reason: OfferReason
    /// Seconds saved; negative when the gain is not time.
    var saved: Double
    var via: String?
}

nonisolated extension AlternativeCandidate: Equatable where Route: Equatable {}
nonisolated extension AlternativeOffer: Equatable where Route: Equatable {}

nonisolated enum Alternatives {
    private static let onRouteMeters = 25.0
    private static let sampleMeters = 40.0
    /// A candidate this much along the current route is the current route.
    private static let sameRoute = 0.7
    private static let minSavingSec = 120.0
    private static let minSavingShare = 0.1
    private static let maxPenaltySec = 60.0
    private static let protectedGain = 0.2
    private static let majorRoadCut = 0.2
    private static let crossingsCut = 0.8

    static let checkIntervalSec = 120.0
    private static let minRemainingSec = 600.0
    private static let minToManeuverSec = 70.0

    /// Check only on a long stretch with no turn coming up.
    static func shouldCheck(remainingSec: Double, toManeuverSec: Double) -> Bool {
        remainingSec > minRemainingSec && toManeuverSec > minToManeuverSec
    }

    static func overlapShare(_ geometry: [Coordinates], route: NavRoute, from fromS: Double) -> Double {
        var samples: [Coordinates] = []
        var since = Double.infinity
        for (i, point) in geometry.enumerated() {
            if i > 0 { since += Geodesy.distanceMeters(geometry[i - 1], point) }
            if since >= sampleMeters {
                samples.append(point)
                since = 0
            }
        }
        guard !samples.isEmpty else { return 0 }
        let near = samples.filter { Geodesy.distanceMeters($0, route.point(at: route.distanceAlong($0, from: fromS))) <= onRouteMeters }
        return Double(near.count) / Double(samples.count)
    }

    /// The candidate that is the route already being followed, if one is.
    static func currentCandidate<Route>(_ candidates: [AlternativeCandidate<Route>]) -> AlternativeCandidate<Route>? {
        currentIndex(candidates).map { candidates[$0] }
    }

    private static func currentIndex<Route>(_ candidates: [AlternativeCandidate<Route>]) -> Int? {
        guard let closest = candidates.indices.max(by: { candidates[$0].overlap < candidates[$1].overlap }) else { return nil }
        return candidates[closest].overlap >= sameRoute ? closest : nil
    }

    /// The best candidate that beats the current route by enough to interrupt for.
    static func chooseOffer<Route>(_ candidates: [AlternativeCandidate<Route>], mode: String, remainingSec: Double) -> AlternativeOffer<Route>? {
        let current = currentIndex(candidates)
        let baseline = current.map { candidates[$0].metrics }
        let baselineDuration = baseline?.duration ?? remainingSec
        let others = candidates.indices.filter { $0 != current }.map { candidates[$0] }

        let offers = others.compactMap { c -> AlternativeOffer<Route>? in
            let saved = baselineDuration - c.metrics.duration
            let offer = { (reason: OfferReason) in AlternativeOffer(route: c.route, reason: reason, saved: saved, via: c.metrics.via) }
            if saved >= max(minSavingSec, minSavingShare * baselineDuration) { return offer(.faster) }
            guard saved >= -maxPenaltySec, let baseline else { return nil }
            if mode == "cycling" || mode == "biking", c.metrics.protectedShare >= baseline.protectedShare + protectedGain {
                return offer(.protected)
            }
            let quieter = c.metrics.majorRoadShare <= baseline.majorRoadShare - majorRoadCut
                || Double(c.metrics.crossings) < Double(baseline.crossings) * crossingsCut
            return mode == "walking" && quieter ? offer(.quieter) : nil
        }
        return offers.max { $0.saved < $1.saved }
    }
}
