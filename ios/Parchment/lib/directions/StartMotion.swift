import Foundation

// The web's lib/directions/start-motion.ts: which way the traveller faces at a current-location origin.

nonisolated struct HeadingSources: Equatable, Sendable {
    var course: Double?
    var speed: Double?
    var compass: Double?
    var compassAccuracy: Double?

    init(course: Double?, speed: Double?, compass: Double?, compassAccuracy: Double? = nil) {
        self.course = course
        self.speed = speed
        self.compass = compass
        self.compassAccuracy = compassAccuracy
    }
}

/// The origin's heading (whole degrees) and speed (m/s), sent so the router starts you off the way you face.
nonisolated struct StartMotion: Equatable, Sendable {
    var heading: Int?
    var speed: Double?

    init(heading: Int? = nil, speed: Double? = nil) {
        self.heading = heading
        self.speed = speed
    }

    /// Below this the GPS course is noise.
    static let minCourseSpeed = 1.0
    private static let maxCompassError = 30.0

    static func compassReliable(_ accuracy: Double?) -> Bool {
        guard let accuracy else { return true }
        return accuracy >= 0 && accuracy <= maxCompassError
    }

    /// Their course while moving, else a calibrated compass.
    static func travellerHeading(_ sources: HeadingSources) -> Double? {
        if let course = sources.course, course.isFinite, let speed = sources.speed, speed.isFinite, speed >= minCourseSpeed {
            return course
        }
        guard let compass = sources.compass, compass.isFinite, compassReliable(sources.compassAccuracy) else { return nil }
        return compass
    }

    init(_ sources: HeadingSources) {
        self.init(
            heading: Self.travellerHeading(sources).map { Int($0.rounded()) % 360 },
            speed: sources.speed.flatMap { $0.isFinite ? Swift.max(0, $0) : nil }
        )
    }
}
