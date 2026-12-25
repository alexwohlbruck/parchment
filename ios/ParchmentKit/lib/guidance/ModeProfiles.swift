import Foundation

/// The web's `lib/guidance/mode-profiles.ts`: everything guidance tunes per way of travelling.
public nonisolated struct ModeProfile: Equatable, Sendable {
    public nonisolated struct Camera: Equatable, Sendable {
        public var minAhead: Double
        public var maxAhead: Double
        public var minZoom: Double
        public var maxZoom: Double
        public var minManeuverZone: Double
        public var pitchScale: Double
    }

    /// Prompts and framing are sized for this speed when the traveller is slower, m/s.
    public var baseSpeed: Double
    /// Distance from the leg's end that counts as arrived.
    public var arrivalRadius: Double
    /// Distance from a segment's end at which its handoff card shows.
    public var handoffRadius: Double
    /// Kalman jerk noise: higher follows sharper speed changes.
    public var jerkSigma: Double
    /// Below this reported speed a fix counts as stationary.
    public var stillSpeed: Double
    /// Fastest plausible travel, m/s; a fix implying more is a glitch.
    public var maxSpeed: Double
    /// What dead reckoning settles to when nothing says how fast the traveller is going.
    public var coastSpeed: Double
    public var camera: Camera
    public var speedometer: Bool
    public var speedLimit: Bool

    public static let profiles: [String: ModeProfile] = [
        "driving": ModeProfile(
            baseSpeed: 13.9, arrivalRadius: 30, handoffRadius: 40, jerkSigma: 1.5, stillSpeed: 0.7, maxSpeed: 45, coastSpeed: 8,
            camera: Camera(minAhead: 150, maxAhead: 2000, minZoom: 13, maxZoom: 17.5, minManeuverZone: 180, pitchScale: 1),
            speedometer: true, speedLimit: true),
        "cycling": ModeProfile(
            baseSpeed: 5, arrivalRadius: 20, handoffRadius: 30, jerkSigma: 1, stillSpeed: 0.5, maxSpeed: 12, coastSpeed: 3,
            camera: Camera(minAhead: 90, maxAhead: 600, minZoom: 15, maxZoom: 18, minManeuverZone: 80, pitchScale: 0.9),
            speedometer: true, speedLimit: false),
        "walking": ModeProfile(
            baseSpeed: 1.4, arrivalRadius: 15, handoffRadius: 20, jerkSigma: 0.5, stillSpeed: 0.3, maxSpeed: 2.5, coastSpeed: 1,
            camera: Camera(minAhead: 50, maxAhead: 250, minZoom: 16.5, maxZoom: 18.5, minManeuverZone: 40, pitchScale: 0.8),
            speedometer: false, speedLimit: false),
        "transit": ModeProfile(
            baseSpeed: 10, arrivalRadius: 40, handoffRadius: 40, jerkSigma: 1.5, stillSpeed: 0.7, maxSpeed: 40, coastSpeed: 6,
            camera: Camera(minAhead: 300, maxAhead: 2500, minZoom: 12.5, maxZoom: 16.5, minManeuverZone: 0, pitchScale: 0.6),
            speedometer: false, speedLimit: false),
    ]

    /// Server and client spell modes a few ways; bike-share rides are cycling. Unknown modes drive.
    public static func of(_ mode: String) -> ModeProfile {
        profiles[TravelMode.canonical(mode)] ?? profiles["driving"]!
    }
}
