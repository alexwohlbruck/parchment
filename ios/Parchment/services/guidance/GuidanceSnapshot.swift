import Foundation
import ParchmentKit

/// What a guided leg needs to resume after the app was cut short: written on start, reroute and leg change, deleted on
/// stop. A launch within 30 minutes of an unfinished leg offers to continue.
nonisolated struct GuidanceSnapshot: Codable, Equatable, Sendable {
    var trip: TripOption
    var legIndex: Int
    var segments: [TimelineSegment]
    var startedAt: Date
    var destination: String?
    var writtenAt: Date

    static let resumeWindow: TimeInterval = 30 * 60
    private static let key = "guidance-snapshot"

    @MainActor
    static func write(_ session: GuidanceStore.Session, defaults: UserDefaults = .standard) {
        let snapshot = GuidanceSnapshot(trip: session.trip, legIndex: session.legIndex, segments: session.segments,
                                        startedAt: session.startedAt, destination: session.destination, writtenAt: .now)
        defaults.set(try? JSONEncoder().encode(snapshot), forKey: key)
    }

    static func clear(defaults: UserDefaults = .standard) {
        defaults.removeObject(forKey: key)
    }

    /// The snapshot worth offering: recent enough to pick up again.
    static func resumable(now: Date = .now, defaults: UserDefaults = .standard) -> GuidanceSnapshot? {
        guard let data = defaults.data(forKey: key), let snapshot = try? JSONDecoder().decode(GuidanceSnapshot.self, from: data)
        else { return nil }
        return now.timeIntervalSince(snapshot.writtenAt) <= resumeWindow ? snapshot : nil
    }
}
