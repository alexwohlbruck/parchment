import Foundation

/// `POST /directions/ { elevation: true }`'s `elevationProfile` (31n): heights in metres along a route.
public nonisolated struct RouteElevation: Codable, Equatable, Sendable {
    /// Metres from the start, rising.
    public var distances: [Double]
    public var elevations: [Double]
    public var ascent: Double
    public var descent: Double

    public static let maxSamples = 200
    /// Climbs smaller than this are GPS and DEM noise, not hills.
    public static let noise = 3.0
    /// A top closer than this above you is already reached.
    public static let topMargin = 5.0

    public init(distances: [Double], elevations: [Double], ascent: Double, descent: Double) {
        self.distances = distances
        self.elevations = elevations
        self.ascent = ascent
        self.descent = descent
    }

    /// Walks and rides show heights; transit and driving don't.
    public static func isShown(for mode: String) -> Bool {
        ["walking", "cycling"].contains(TravelMode.canonical(mode))
    }

    /// A `trips[]` entry's `elevationProfile` (beside `trip`, or inside it), when it has enough samples to draw.
    public static func from(_ entry: JSONValue?) -> RouteElevation? {
        (entry?["elevationProfile"] ?? entry?["trip"]?["elevationProfile"])?.decode(RouteElevation.self).flatMap { $0.isEmpty ? nil : $0 }
    }

    public var isEmpty: Bool { distances.count < 2 || distances.count != elevations.count }
    public var length: Double { distances.last ?? 0 }
    public var lowest: Double { elevations.min() ?? 0 }
    public var highest: Double { elevations.max() ?? 0 }

    /// The height `distance` metres along, between samples.
    public func elevation(at distance: Double) -> Double? {
        guard !isEmpty else { return nil }
        let s = min(max(distance, distances[0]), length)
        guard let upper = distances.firstIndex(where: { $0 >= s }), upper > 0 else { return elevations[0] }
        let span = distances[upper] - distances[upper - 1]
        let f = span > 0 ? (s - distances[upper - 1]) / span : 0
        return elevations[upper - 1] + (elevations[upper] - elevations[upper - 1]) * f
    }

    /// Metres to the highest point still ahead, or nil once it's behind or level with you.
    public func toTop(from distance: Double) -> Double? {
        guard let here = elevation(at: distance) else { return nil }
        let ahead = distances.indices.filter { distances[$0] > distance }
        guard let top = ahead.max(by: { elevations[$0] < elevations[$1] }), elevations[top] - here > Self.topMargin else { return nil }
        return distances[top] - distance
    }

    /// The route walked the other way.
    public var reversed: RouteElevation {
        RouteElevation(distances: distances.reversed().map { length - $0 }, elevations: elevations.reversed(), ascent: descent, descent: ascent)
    }

    /// A profile from heights along a line (Backtrack's fixes), at most `maxSamples` evenly spaced.
    public static func sampled(_ points: [(Coordinates, Double)], maxSamples: Int = maxSamples) -> RouteElevation? {
        guard points.count >= 2 else { return nil }
        var along = [0.0]
        for i in 1..<points.count { along.append(along[i - 1] + Geodesy.distanceMeters(points[i - 1].0, points[i].0)) }
        let raw = RouteElevation(distances: along, elevations: points.map(\.1), ascent: 0, descent: 0)
        guard raw.length > 0 else { return nil }
        let count = min(points.count, maxSamples)
        let distances = (0..<count).map { raw.length * Double($0) / Double(count - 1) }
        let elevations = distances.map { raw.elevation(at: $0) ?? 0 }
        let (ascent, descent) = climb(points.map(\.1))
        return RouteElevation(distances: distances, elevations: elevations, ascent: ascent, descent: descent)
    }

    /// Total climb and drop, counting a change only once it passes `noise`.
    public static func climb(_ elevations: [Double], noise: Double = noise) -> (ascent: Double, descent: Double) {
        guard var anchor = elevations.first else { return (0, 0) }
        var ascent = 0.0, descent = 0.0
        var rising: Bool?
        for e in elevations.dropFirst() {
            let change = e - anchor
            guard abs(change) >= noise else { continue }
            if change > 0 { ascent += change } else { descent -= change }
            rising = change > 0
            anchor = e
        }
        let rest = (elevations.last ?? anchor) - anchor
        if rising == true, rest > 0 { ascent += rest }
        if rising == false, rest < 0 { descent -= rest }
        return (ascent, descent)
    }
}
