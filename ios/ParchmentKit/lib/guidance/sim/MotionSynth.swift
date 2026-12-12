#if DEBUG
import Foundation

/// The web's `dev/gpx-simulator/motion-synth.ts`: device motion to match a simulated trip, a phone barely jostled while
/// the traveller stands, bouncing with each step on foot, shaken in a vehicle.
public nonisolated enum MotionSynth {
    private static let gravity = 9.81
    private static let movingSpeed = 0.3
    /// Faster than this is a vehicle, not a walk.
    private static let walkingTopSpeed = 3.0
    private static let stride = 0.7
    private static let stepBounce = 2.5
    private static let movingShake = 0.6
    private static let standingShake = 0.02

    /// Acceleration including gravity at `t` seconds for a traveller moving at `speed` m/s.
    public static func acceleration(_ t: Double, speed: Double, random: inout SeededRandom) -> Vec3 {
        func jitter(_ shake: Double) -> Double { shake * (2 * random.next() - 1) }
        if speed <= movingSpeed {
            return Vec3(x: jitter(standingShake), y: jitter(standingShake), z: gravity + jitter(standingShake))
        }
        if speed > walkingTopSpeed {
            return Vec3(x: jitter(movingShake), y: jitter(movingShake), z: gravity + jitter(movingShake))
        }
        let bounce = stepBounce * sin(2 * .pi * (speed / stride) * t)
        return Vec3(x: jitter(0.3), y: jitter(0.3), z: gravity + bounce + jitter(0.3))
    }
}
#endif
