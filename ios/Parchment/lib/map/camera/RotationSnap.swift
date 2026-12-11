import ParchmentKit

/// The web's `rotation-snap.ts`: where a settled rotation should ease to, or nil to leave it.
nonisolated enum RotationSnap {
    static let duration = 0.3

    static func bearing(_ current: Double, center: Coordinates, northUpSnap: Bool, gridSnapMode: GridSnapMode,
                        cities: [GriddedCity]) -> Double? {
        var targets: [Double] = northUpSnap ? [0] : []
        if gridSnapMode != .off, let city = GridOrientation.city(at: center, in: cities) {
            targets += GridOrientation.orientations(city.bearing, mode: gridSnapMode)
        }
        guard let best = targets.min(by: {
            GridOrientation.angularDistance(current, $0) < GridOrientation.angularDistance(current, $1)
        }) else { return nil }
        let delta = GridOrientation.angularDistance(current, best)
        return delta > GridOrientation.snapThresholdDeg || delta < 0.1 ? nil : best
    }
}
