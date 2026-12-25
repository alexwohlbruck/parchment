import Foundation

/// A trip the watch guides, kept so a relaunch picks it up again (as the phone's `GuidanceSnapshot`): written on start
/// and on each reroute, removed when the trip ends or arrives.
public nonisolated struct WatchTripSnapshot: Codable, Equatable, Sendable {
    public var segments: [TimelineSegment]
    public var destination: String
    public var planId: String?
    public var startedAt: Date
    public var muted: Bool
    /// Metres along the trip when last written, so a restored trip starts where it was.
    public var distanceAlong: Double
    public var writtenAt: Date

    /// Progress is rewritten after moving this far.
    public static let progressStep = 50.0

    /// As the phone: a trip cut short this recently resumes.
    public static let resumeWindow: TimeInterval = 30 * 60

    public init(segments: [TimelineSegment], destination: String, planId: String?, startedAt: Date, muted: Bool, distanceAlong: Double = 0,
                writtenAt: Date) {
        self.segments = segments
        self.destination = destination
        self.planId = planId
        self.startedAt = startedAt
        self.muted = muted
        self.distanceAlong = distanceAlong
        self.writtenAt = writtenAt
    }

    public func isResumable(now: Date) -> Bool {
        !segments.isEmpty && now.timeIntervalSince(writtenAt) <= Self.resumeWindow
    }
}
