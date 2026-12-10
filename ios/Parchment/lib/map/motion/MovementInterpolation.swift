import Foundation
import ParchmentKit

/// `movement-interpolation.ts`: a glide from where a marker is drawn to its newest sample, then dead reckoning along
/// the sample's speed and heading for a short while.
nonisolated enum MovementInterpolation {
    struct Velocity: Equatable, Sendable {
        var speedMps: Double
        var headingDeg: Double
    }

    struct Tangent: Equatable, Sendable {
        var dLat: Double
        var dLng: Double
    }

    struct Track: Equatable, Sendable {
        var from: Coordinates
        var to: Coordinates
        /// Milliseconds on the caller's clock.
        var segmentStart: Double
        var segmentDuration: Double
        var fromVelocity: Velocity?
        var postSpeed: Double?
        var postHeading: Double?
        var toSampleTimestamp: Double
        var hermiteT0: Tangent?
        var hermiteT1: Tangent?
    }

    struct Sample: Equatable, Sendable {
        var position: Coordinates
        var speed: Double?
        var heading: Double?
        var timestampMs: Double
    }

    static let stalenessCapSeconds = 30.0
    static let minDeadReckoningSpeed = 0.5
    private static let minTweenMs = 200.0
    private static let maxTweenMs = 1000.0

    static func easeOut(_ u: Double) -> Double {
        if u <= 0 { return 0 }
        if u >= 1 { return 1 }
        let inv = 1 - u
        return 1 - inv * inv * inv
    }

    private static func velocityVector(_ origin: Coordinates, speed: Double, heading: Double) -> Tangent {
        let rad = Double.pi / 180
        let dLatM = speed * cos(heading * rad), dLngM = speed * sin(heading * rad)
        return Tangent(dLat: dLatM / Geodesy.earthRadiusMeters / rad,
                       dLng: dLngM / (Geodesy.earthRadiusMeters * cos(origin.lat * rad)) / rad)
    }

    static func hermite(_ p0: Coordinates, _ p1: Coordinates, _ t0: Tangent, _ t1: Tangent, _ u: Double) -> Coordinates {
        let uu = min(max(u, 0), 1), u2 = uu * uu, u3 = u2 * uu
        let h00 = 2 * u3 - 3 * u2 + 1, h10 = u3 - 2 * u2 + uu, h01 = -2 * u3 + 3 * u2, h11 = u3 - u2
        return Coordinates(lat: h00 * p0.lat + h10 * t0.dLat + h01 * p1.lat + h11 * t1.dLat,
                           lng: h00 * p0.lng + h10 * t0.dLng + h01 * p1.lng + h11 * t1.dLng)
    }

    private static func lerp(_ a: Coordinates, _ b: Coordinates, _ t: Double) -> Coordinates {
        Coordinates(lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t)
    }

    static func predict(_ track: Track, now: Double) -> Coordinates {
        let elapsed = now - track.segmentStart
        if elapsed < track.segmentDuration {
            let u = elapsed / track.segmentDuration
            if let t0 = track.hermiteT0, let t1 = track.hermiteT1 { return hermite(track.from, track.to, t0, t1, u) }
            return lerp(track.from, track.to, easeOut(u))
        }
        let sinceArrival = (elapsed - track.segmentDuration) / 1000
        guard sinceArrival <= stalenessCapSeconds else { return track.to }
        if let speed = track.postSpeed, speed > minDeadReckoningSpeed, let heading = track.postHeading {
            return Geodesy.project(track.to, speedMps: speed, headingDeg: heading, seconds: sinceArrival)
        }
        return track.to
    }

    static func buildTrack(rendered: Coordinates?, previous: Track?, sample: Sample, now: Double) -> Track {
        guard let rendered else {
            return Track(from: sample.position, to: sample.position, segmentStart: now, segmentDuration: 0, fromVelocity: nil,
                         postSpeed: sample.speed, postHeading: sample.heading, toSampleTimestamp: sample.timestampMs)
        }
        var speed = sample.speed, heading = sample.heading
        if let previous, speed == nil || heading == nil {
            let dt = (sample.timestampMs - previous.toSampleTimestamp) / 1000
            let distance = Geodesy.distanceMeters(previous.to, sample.position)
            if dt >= 0.05, distance >= 1 {
                if speed == nil { speed = distance / dt }
                if heading == nil { heading = Geodesy.bearingDeg(previous.to, sample.position) }
            }
        }
        let duration = min(max(Geodesy.distanceMeters(rendered, sample.position) / 5, minTweenMs), maxTweenMs)
        let fromVelocity = previous.flatMap { p in p.postSpeed.flatMap { s in p.postHeading.map { Velocity(speedMps: s, headingDeg: $0) } } }
        var t0: Tangent?, t1: Tangent?
        if let entry = fromVelocity, entry.speedMps > minDeadReckoningSpeed, let speed, speed > minDeadReckoningSpeed, let heading {
            let seconds = duration / 1000
            let a = velocityVector(rendered, speed: entry.speedMps, heading: entry.headingDeg)
            let b = velocityVector(sample.position, speed: speed, heading: heading)
            t0 = Tangent(dLat: a.dLat * seconds, dLng: a.dLng * seconds)
            t1 = Tangent(dLat: b.dLat * seconds, dLng: b.dLng * seconds)
        }
        return Track(from: rendered, to: sample.position, segmentStart: now, segmentDuration: duration, fromVelocity: fromVelocity,
                     postSpeed: speed, postHeading: heading, toSampleTimestamp: sample.timestampMs, hermiteT0: t0, hermiteT1: t1)
    }
}

/// `marker-pace.ts`: move a marker only once it has drifted half a screen pixel, and say how long to sleep before the
/// next look, so a still marker costs nothing.
nonisolated enum MarkerPace {
    enum Next: Equatable { case done, after(Double) }

    struct Step: Equatable {
        var position: Coordinates
        var move: Bool
        var next: Next
    }

    private static let stepPx = 0.5
    private static let lookaheadMs = 400.0
    private static let maxSleepMs = 500.0
    private static let stillMps = 0.01
    private static let settleM = 0.05

    static func step(_ at: (Double) -> Coordinates, now: Double, drawn: Coordinates?, metersPerPixel: Double) -> Step {
        let ahead = at(now + lookaheadMs), position = at(now)
        let stepM = stepPx * max(metersPerPixel, 0)
        let offset = drawn.map { Geodesy.distanceMeters($0, position) } ?? .infinity
        let speed = Geodesy.distanceMeters(position, ahead) / lookaheadMs * 1000
        if speed < stillMps {
            let rest = drawn.map { Geodesy.distanceMeters($0, ahead) } ?? .infinity
            return Step(position: ahead, move: rest > settleM, next: .done)
        }
        let move = offset >= stepM
        let remaining = move ? stepM : stepM - offset
        return Step(position: position, move: move, next: .after(min(remaining / speed * 1000, maxSleepMs)))
    }
}
