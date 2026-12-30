import Foundation

/// A display's idle car tracker. Only road positions ever feed back into prediction.
public nonisolated final class CarFreeRoam {
    private let gate = FixGate()
    private let matcher = RoadMatcher()
    private let center = CarLaneCenter()
    private var latest = -Double.infinity
    private var lastSeen = -Double.infinity
    public private(set) var pose: TrackedPosition?

    public init() {}

    public func reset() {
        latest = -.infinity
        lastSeen = -.infinity
        pose = nil
        gate.reset()
        matcher.reset()
        center.reset()
    }

    @discardableResult
    public func receive(_ fix: Fix, scene: CarRoadScene?) -> Bool {
        guard fix.t > lastSeen, fix.accuracy >= 0, fix.t >= (pose?.t ?? -.infinity) else { return false }
        lastSeen = fix.t
        let verdict = gate.push(fix)
        guard verdict.moved else { return false }
        if verdict == .reanchored {
            matcher.reset()
            center.reset()
        }
        latest = fix.t
        place(at: latest, scene: scene)
        return true
    }

    /// Re-evaluate the same fix when the first street tiles land, without counting a second observation.
    public func refresh(_ scene: CarRoadScene) {
        if let pose, !pose.estimated { place(at: pose.t, scene: scene) }
    }

    @discardableResult
    public func coast(at t: Double, scene: CarRoadScene?) -> Bool {
        guard let pose, pose.speed >= 0.7, t > pose.t, t - latest >= 1.5,
              t - latest <= (pose.speed >= 12 ? 90 : 10) else { return false }
        place(at: t, scene: scene)
        return true
    }

    private func place(at t: Double, scene: CarRoadScene?) {
        guard var track = gate.estimate(t) else { return }
        // The gate has a grace period before it starts dead reckoning. Even that first
        // interpolated frame is not a GPS observation and cannot confirm a lane change.
        if t > latest { track.estimated = true }
        let snap = matcher.match(track, roads: scene?.roads ?? [])
        if let snap, track.estimated { gate.follow(t, position: snap.position, bearing: snap.bearing) }
        track.position = center.position(track, snap: snap, lanes: scene?.lanes ?? [])
        track.heading = snap?.bearing ?? track.heading
        pose = track
    }
}
