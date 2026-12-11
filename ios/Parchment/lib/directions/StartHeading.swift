import Foundation

/// The server's `lib/directions/start-heading.ts`: whether the route must leave the way the traveller faces.
nonisolated enum StartHeading {
    /// Above this a cyclist is riding with traffic and cannot simply turn round.
    static let heldCyclingSpeed = 4.0

    static func holds(mode: String, speed: Double?) -> Bool {
        if mode == "driving" { return true }
        if mode == "cycling" || mode == "biking" { return (speed ?? 0) > heldCyclingSpeed }
        return false
    }

    /// The heading to hold the router to at the start of a `mode` segment, if any.
    static func heading(_ origin: StartMotion?, mode: String) -> Int? {
        guard let heading = origin?.heading else { return nil }
        return holds(mode: mode, speed: origin?.speed) ? heading : nil
    }
}
