import Foundation

/// The web's `lib/guidance/spring.ts`: a critically damped spring (SmoothDamp), frame-rate independent.
/// About 59% of the gap closes in `smoothTime`, 95% in 2.4×.
public nonisolated struct DampedSpring: Equatable, Sendable {
    public var value: Double
    public var velocity = 0.0

    public init(_ value: Double) {
        self.value = value
    }

    @discardableResult
    public mutating func step(to target: Double, smoothTime: Double, dt: Double) -> Double {
        if smoothTime <= 0 || dt <= 0 {
            if smoothTime <= 0 {
                value = target
                velocity = 0
            }
            return value
        }
        let omega = 2 / smoothTime
        let x = omega * dt
        let decay = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x)
        let change = value - target
        let temp = (velocity + omega * change) * dt
        velocity = (velocity - omega * temp) * decay
        value = target + (change + temp) * decay
        return value
    }

    /// Steps along the shortest arc; the result is in [0, 360).
    @discardableResult
    public mutating func stepAngle(to target: Double, smoothTime: Double, dt: Double) -> Double {
        step(to: value + Bearing.delta(value, target), smoothTime: smoothTime, dt: dt)
        value = Bearing.normalize(value)
        return value
    }
}

public nonisolated enum Bearing {
    /// Signed shortest difference `to − from`, in (−180, 180].
    public static func delta(_ from: Double, _ to: Double) -> Double {
        let d = jsMod(jsMod(to - from, 360) + 540, 360) - 180
        return d == -180 ? 180 : d
    }

    public static func normalize(_ deg: Double) -> Double {
        jsMod(jsMod(deg, 360) + 360, 360)
    }

    /// JavaScript's `%`: the remainder takes the dividend's sign.
    private static func jsMod(_ a: Double, _ b: Double) -> Double {
        a.truncatingRemainder(dividingBy: b)
    }
}
