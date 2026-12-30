import Foundation

/// The web's `lib/guidance/heading-filter.ts`. A complementary filter: gyro yaw rate for smooth turning between fixes,
/// pulled toward a reference bearing (route or GPS course) to cancel drift.
public nonisolated struct HeadingFilter: Sendable {
    public private(set) var value: Double?
    private var lastT: Double?

    /// Integrates yaw rate (deg/s, clockwise positive) up to `t` seconds.
    public mutating func integrate(_ t: Double, yawRate: Double?) {
        defer { lastT = t }
        guard let heading = value, let lastT, let yawRate else { return }
        let dt = min(0.2, max(0, t - lastT))
        value = Bearing.normalize(heading + yawRate * dt)
    }

    /// Blends toward `reference` with `gain` in [0, 1]: 1 adopts it outright.
    public mutating func correct(_ reference: Double, gain: Double) {
        guard let heading = value else {
            value = Bearing.normalize(reference)
            return
        }
        value = Bearing.normalize(heading + Bearing.delta(heading, reference) * gain)
    }

    public mutating func reset() {
        value = nil
        lastT = nil
    }
}
