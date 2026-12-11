import Foundation

/// The web's `lib/guidance/framing-speed.ts`: the speed the follow camera sizes its view for, held in coarse bands so a
/// few mph of wobble never reaches the zoom, while a real change moves it once.
nonisolated struct FramingSpeed: Sendable {
    /// Band speeds, m/s, about 1.6× apart; a band's edges sit halfway (geometrically) to its neighbours.
    static let bands = [1.5, 2.5, 4, 6.5, 10, 16, 25, 40]
    /// How far past a band edge the speed has to go before the band is questioned.
    private static let edgeMargin = 0.1
    private static let sampleSec = 0.25
    private static let windowSec = 4.0
    /// Accelerating zooms out sooner than slowing zooms in.
    private static let holdFasterSec = 2.0
    private static let holdSlowerSec = 4.0
    /// Zoom changes smaller than this aren't worth moving the camera for.
    static let zoomDeadBand = 0.15

    private var samples: [(t: Double, v: Double)] = []
    private var band = -1
    /// Direction of a pending band change and when it began.
    private var pending: (up: Bool, since: Double)?

    private static func edgeBelow(_ band: Int) -> Double {
        band == 0 ? 0 : (bands[band - 1] * bands[band]).squareRoot()
    }

    private static func edgeAbove(_ band: Int) -> Double {
        band == bands.count - 1 ? .infinity : (bands[band] * bands[band + 1]).squareRoot()
    }

    static func band(for speed: Double) -> Int {
        var band = 0
        while band < bands.count - 1 && speed >= edgeAbove(band) { band += 1 }
        return band
    }

    private static func median(_ values: [Double]) -> Double {
        let sorted = values.sorted()
        let mid = sorted.count >> 1
        return sorted.count % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2
    }

    /// Feeds the latest speed (m/s) at `nowSec`; returns the band speed to frame for.
    mutating func step(_ speed: Double, nowSec: Double) -> Double {
        if let last = samples.last, nowSec - last.t < Self.sampleSec {} else { samples.append((nowSec, speed)) }
        samples.removeAll { $0.t < nowSec - Self.windowSec }
        let typical = Self.median(samples.map(\.v))

        if band < 0 { band = Self.band(for: typical) }
        let up = typical > Self.edgeAbove(band) * (1 + Self.edgeMargin)
        let down = typical < Self.edgeBelow(band) * (1 - Self.edgeMargin)
        if !up && !down {
            pending = nil
        } else {
            if pending?.up != up { pending = (up, nowSec) }
            if let pending, nowSec - pending.since >= (up ? Self.holdFasterSec : Self.holdSlowerSec) {
                band = Self.band(for: typical)
                self.pending = nil
            }
        }
        return Self.bands[band]
    }

    /// Keeps the held zoom unless the target has moved far enough, or a maneuver is pulling the view in.
    static func holdZoom(_ held: Double?, target: Double, framingManeuver: Bool) -> Double {
        guard let held, !framingManeuver, abs(target - held) <= zoomDeadBand else { return target }
        return held
    }
}
