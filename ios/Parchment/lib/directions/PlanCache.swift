import Foundation
import ParchmentKit

// The web's services/directions/plan-cache.ts, kept in memory for the process's life instead of sessionStorage.

/// One entry: the latest plan.
final class PlanCache {
    static let timedTTL: TimeInterval = 30 * 60

    /// A leave-now plan goes stale as its trains leave.
    static let leaveNowTTL: TimeInterval = 2 * 60

    private let now: () -> Date
    private var entry: (key: String, savedAt: Date, response: TripsResponse)?

    init(now: @escaping () -> Date = { .now }) {
        self.now = now
    }

    /// The request without the fields that change on every send: its id, the vehicles, and the origin's heading and speed.
    nonisolated static func key(_ request: TripRequestBody) -> String {
        var stripped = request
        stripped.requestId = ""
        stripped.availableVehicles = []
        stripped.waypoints = request.waypoints.map { stop in
            var stop = stop
            stop.heading = nil
            stop.speed = nil
            return stop
        }
        guard let value = try? JSONValue.encoding(stripped), case .object(var fields) = value else { return "" }
        fields.removeValue(forKey: "requestId")
        fields.removeValue(forKey: "availableVehicles")
        return JSONText.string(.object(fields))
    }

    func read(_ key: String, ttl: TimeInterval) -> TripsResponse? {
        guard let entry, entry.key == key, now().timeIntervalSince(entry.savedAt) <= ttl else { return nil }
        return entry.response
    }

    func write(_ key: String, _ response: TripsResponse) {
        entry = (key, now(), response)
    }

    /// The time-to-live for a plan: short for leave-now, which goes stale as departures pass.
    static func ttl(departureTime: String?) -> TimeInterval {
        departureTime?.isEmpty == false ? timedTTL : leaveNowTTL
    }
}
