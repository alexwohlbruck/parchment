import Foundation
import ParchmentKit

/// `friend-location.ts`: staleness, sample order and the broadcaster's timing rules.
nonisolated enum FriendLocation {
    static let minBroadcastInterval: TimeInterval = 2
    static let minBroadcastDistance = 3.0
    static let stationaryRefresh: TimeInterval = 5 * 60
    static let heartbeat: TimeInterval = 60
    static let maxResendFixAge: TimeInterval = 30 * 60
    static let maxBroadcastBackoff: TimeInterval = 5 * 60
    /// Twice the stationary refresh.
    static let staleAfter: TimeInterval = 2 * stationaryRefresh

    static func isStale(_ updatedAt: Date, now: Date) -> Bool {
        now.timeIntervalSince(updatedAt) > staleAfter
    }

    /// Equal counts as newer, so a replayed push of the same sample still applies.
    static func isNewerSample(_ existing: Date?, _ incoming: Date) -> Bool {
        guard let existing else { return true }
        return incoming >= existing
    }

    static func backoff(failures: Int) -> TimeInterval {
        guard failures > 0 else { return 0 }
        return min(maxBroadcastBackoff, minBroadcastInterval * pow(2, Double(failures)))
    }

    /// `shouldBroadcast` without its in-flight and enabled checks.
    static func shouldBroadcast(_ fix: Coordinates, now: Date, retryAt: Date?, lastTime: Date?, lastPosition: Coordinates?) -> Bool {
        if let retryAt, now < retryAt { return false }
        guard let lastTime, let lastPosition else { return true }
        let elapsed = now.timeIntervalSince(lastTime)
        if elapsed < minBroadcastInterval { return false }
        if elapsed >= stationaryRefresh { return true }
        return haversineMeters(lastPosition, fix) >= minBroadcastDistance
    }

    static func haversineMeters(_ a: Coordinates, _ b: Coordinates) -> Double {
        let rad = Double.pi / 180
        let dLat = (b.lat - a.lat) * rad, dLng = (b.lng - a.lng) * rad
        let h = sin(dLat / 2) * sin(dLat / 2) + cos(a.lat * rad) * cos(b.lat * rad) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * Geodesy.earthRadiusMeters * atan2(h.squareRoot(), (1 - h).squareRoot())
    }
}
