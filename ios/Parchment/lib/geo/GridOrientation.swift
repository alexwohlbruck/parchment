import Foundation
import ParchmentKit

/// A city whose streets run at one bearing off north, as `GRIDDED_CITIES` lists them.
nonisolated struct GriddedCity: Decodable, Equatable, Sendable {
    let name: String
    let center: Coordinates
    /// Degrees clockwise from true north.
    let bearing: Double
    let radiusKm: Double
}

/// How rotation snaps to a city's street grid, the web's `GridSnapMode`.
nonisolated enum GridSnapMode: String, CaseIterable, Sendable {
    case off
    case northUp = "north-up"
    case all
}

/// The web's `grid-orientation.ts`.
nonisolated enum GridOrientation {
    static let snapThresholdDeg = 7.0

    static func normalized(_ degrees: Double) -> Double {
        (degrees.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360)
    }

    /// The smallest angle between two bearings, in [0, 180].
    static func angularDistance(_ a: Double, _ b: Double) -> Double {
        let diff = normalized(a - b)
        return diff > 180 ? 360 - diff : diff
    }

    /// The city whose radius holds `center`, the nearest when radii overlap.
    static func city(at center: Coordinates, in cities: [GriddedCity]) -> GriddedCity? {
        var best: (city: GriddedCity, km: Double)?
        for city in cities {
            let km = distanceKm(center, city.center)
            if km <= city.radiusKm, km < best?.km ?? .infinity { best = (city, km) }
        }
        return best?.city
    }

    /// The grid's bearings worth snapping to: the upright one for North up only (both at a 45° tie), all four for All.
    static func orientations(_ gridBearing: Double, mode: GridSnapMode) -> [Double] {
        if mode == .off { return [] }
        let base = normalized(gridBearing).truncatingRemainder(dividingBy: 90)
        let all = (0..<4).map { normalized(base + Double($0) * 90) }
        if mode == .all { return all }
        return all.filter { angularDistance($0, 0) <= 45 + 1e-9 }
    }

    /// Great-circle distance as turf's `distance` measures it.
    static func distanceKm(_ a: Coordinates, _ b: Coordinates) -> Double {
        let radians = Double.pi / 180
        let dLat = (b.lat - a.lat) * radians
        let dLng = (b.lng - a.lng) * radians
        let h = pow(sin(dLat / 2), 2) + pow(sin(dLng / 2), 2) * cos(a.lat * radians) * cos(b.lat * radians)
        return 2 * atan2(sqrt(h), sqrt(1 - h)) * 6371.0088
    }
}
