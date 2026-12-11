import Foundation
import ParchmentKit

/// The web's `user-location-layer.ts` heading rules for the location dot's compass beam.
nonisolated enum UserHeading {
    static let defaultSpread = 1.0
    /// About a 30° cone when the compass is sure, 100° when it's uncalibrated or poor.
    static let minSpread = 0.55
    static let maxSpread = 2.4
    private static let tightAccuracy = 10.0
    private static let looseAccuracy = 60.0
    /// Changes smaller than these leave the beam as it is.
    static let headingStep = 1.0
    static let spreadStep = 0.02

    /// The beam's width scale from compass accuracy in degrees; nil gives the default, a negative value the widest.
    static func spread(accuracy: Double?) -> Double {
        guard let accuracy else { return defaultSpread }
        guard accuracy >= 0 else { return maxSpread }
        let t = (min(max(accuracy, tightAccuracy), looseAccuracy) - tightAccuracy) / (looseAccuracy - tightAccuracy)
        return minSpread + t * (maxSpread - minSpread)
    }

    /// The compass when it has a reading, else the course; accuracy only pairs with the compass.
    static func beam(compass: Double?, compassAccuracy: Double?, course: Double?) -> (heading: Double?, spread: Double) {
        guard let compass else { return (course, spread(accuracy: nil)) }
        return (compass, spread(accuracy: compassAccuracy))
    }

    /// Whether a new beam differs enough from the one shown to redraw it.
    static func changed(from shown: (heading: Double?, spread: Double)?, to next: (heading: Double?, spread: Double)) -> Bool {
        guard let shown else { return true }
        guard let was = shown.heading, let now = next.heading else { return (shown.heading == nil) != (next.heading == nil) }
        return abs(now - was) >= headingStep || abs(next.spread - shown.spread) >= spreadStep
    }
}

/// CSS `saturate()` on an sRGB colour, as the web fades the estimated arrow.
nonisolated enum Saturate {
    static func apply(_ c: CSSColor, amount s: Double) -> CSSColor {
        let r = c.red, g = c.green, b = c.blue
        let clamp = { (v: Double) in min(1, max(0, v)) }
        return CSSColor(
            red: clamp((0.213 + 0.787 * s) * r + (0.715 - 0.715 * s) * g + (0.072 - 0.072 * s) * b),
            green: clamp((0.213 - 0.213 * s) * r + (0.715 + 0.285 * s) * g + (0.072 - 0.072 * s) * b),
            blue: clamp((0.213 - 0.213 * s) * r + (0.715 - 0.715 * s) * g + (0.072 + 0.928 * s) * b),
            alpha: c.alpha
        )
    }
}
