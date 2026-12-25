import Foundation
import ParchmentKit

/// Street view's decisions that don't need a screen: how to open, what to face, where a tap moves, when the coverage
/// layer and the control show.
nonisolated enum StreetViewRules {
    /// A tap must look at least this far down to mean the ground.
    static let groundPitch = -5.0
    static let moveSector = 25.0
    static let minMoveMeters = 1.0
    /// Look Around's and Street View's inset map: the block around the viewer.
    static let streetLevelZoom = 17.0

    /// The map's zoom on an image: street level when street view opens, unless already closer; stepping keeps it.
    static func mapZoom(current: Double, opening: Bool) -> Double {
        opening ? max(current, streetLevelZoom) : current
    }

    /// `autoEnabledStreetView`: street view turns coverage on only when none shows, and remembers it did.
    static func autoEnables(coverageVisible: Bool) -> Bool { !coverageVisible }

    /// `faceTarget`: a panorama opened with a target faces it; anything else opens at its own heading.
    static func firstHeading(position: Coordinates?, target: Coordinates?, isPano: Bool, imageHeading: Double) -> Double {
        guard isPano, let position, let target else { return imageHeading }
        return Geodesy.bearingDeg(position, target)
    }

    /// The signed difference from `a` to `b` in degrees, in (−180, 180].
    static func angleDelta(_ a: Double, _ b: Double) -> Double {
        let d = (b - a).truncatingRemainder(dividingBy: 360)
        return d > 180 ? d - 360 : d <= -180 ? d + 360 : d
    }

    /// Tap to move: the nearest candidate within ±25° of the tap's heading and at least 1 m off; nil for a tap in the sky.
    static func move(from position: Coordinates, tapHeading: Double, tapPitch: Double, candidates: [StreetNeighbour], current: String) -> String? {
        guard tapPitch <= groundPitch else { return nil }
        return candidates
            .filter { $0.id != current }
            .map { ($0, Geodesy.distanceMeters(position, $0.position)) }
            .filter { $0.1 >= minMoveMeters && abs(angleDelta(tapHeading, Geodesy.bearingDeg(position, $0.0.position))) <= moveSector }
            .min { $0.1 < $1.1 }?.0.id
    }

    /// The compass points that have somewhere to move to, for VoiceOver's move actions.
    static func moveSectors(from position: Coordinates, candidates: [StreetNeighbour], current: String) -> [Cardinal] {
        let sectors = Set(candidates.compactMap { c -> Cardinal? in
            guard c.id != current, Geodesy.distanceMeters(position, c.position) >= minMoveMeters else { return nil }
            return Cardinal(bearing: Geodesy.bearingDeg(position, c.position))
        })
        return Cardinal.allCases.filter(sectors.contains)
    }

    /// `StreetViewControl`: hidden without a street-view layer, otherwise by the setting.
    static func controlShown(_ visibility: ControlVisibility, hasLayer: Bool, coverageVisible: Bool) -> Bool {
        guard hasLayer else { return false }
        switch visibility {
        case .always: return true
        case .never: return false
        case .whileActive: return coverageVisible
        }
    }

    /// `getDefaultControlSettings`: `while-active` on phones, `always` from 768 pt wide.
    static func defaultControl(width: Double) -> ControlVisibility { width < 768 ? .whileActive : .always }

    /// Preview answers are cached by the point to 5 decimals.
    static func previewKey(_ point: Coordinates) -> String {
        String(format: "%.5f,%.5f", point.lat, point.lng)
    }

    static func mapillaryURL(_ id: String) -> URL? {
        URL(string: "https://www.mapillary.com/app/?pKey=\(id)&focus=photo")
    }
}
