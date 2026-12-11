import Foundation

/// The engine's landmark settings, as `maplibre-strategy.ts`'s `applyLandmarks` and `seasonalLandmarkFlavor` set them.
nonisolated enum Landmarks {
    /// `controls.json`'s `landmarks`: the source, and per map style and flavor the 18 surface floats with seasons off
    /// (`held`) and sampled through the year (`seasonal`).
    struct Controls: Decodable, Equatable, Sendable {
        struct Surfaces: Decodable, Equatable, Sendable {
            var held: [Double]
            var seasonal: [[Double]]
        }

        var sourceId: String
        var sourceLayer: String
        var surfaces: [String: [String: Surfaces]]

        /// Nil for an export that predates landmarks.
        static func parse(controls data: Data) throws -> Controls? {
            struct File: Decodable { var landmarks: Controls? }
            return try JSONDecoder().decode(File.self, from: data).landmarks
        }
    }

    /// Foliage, foliage alt, bark, grass, path and path casing, sRGB 0-1.
    struct Surfaces: Equatable, Sendable {
        var foliage, foliageAlt, bark, grass, path, pathCasing: [Double]

        init?(floats: [Double]) {
            guard floats.count == 18 else { return nil }
            let color = { (index: Int) in Array(floats[index * 3 ..< index * 3 + 3]) }
            (foliage, foliageAlt, bark, grass, path, pathCasing) = (color(0), color(1), color(2), color(3), color(4), color(5))
        }
    }

    struct Options: Equatable, Sendable {
        var sourceId: String
        var sourceLayer: String
        var dark: Bool
        var reducesMotion: Bool
        /// Nil leaves the engine's flavor defaults.
        var surfaces: Surfaces?
        var opacity: Double
    }

    /// The surfaces at the plants' year (0-1), interpolated between the export's samples.
    static func surfaces(_ controls: Controls, mapStyle: String, flavor: MapFlavor, seasons: Bool, year: Double) -> Surfaces? {
        guard let table = controls.surfaces[mapStyle]?[flavor.rawValue] else { return nil }
        guard seasons, !table.seasonal.isEmpty else { return Surfaces(floats: table.held) }
        let count = table.seasonal.count
        let at = (year.truncatingRemainder(dividingBy: 1) + 1).truncatingRemainder(dividingBy: 1) * Double(count)
        let index = Int(at.rounded(.down)) % count
        let t = at - at.rounded(.down)
        let a = table.seasonal[index], b = table.seasonal[(index + 1) % count]
        return Surfaces(floats: zip(a, b).map { $0 + ($1 - $0) * t })
    }

    /// Landmarks ride on the 3D objects (`objects`, nil while they're off) and need the style's source.
    static func options(controls: Controls?, hasSource: (String) -> Bool, objects: MapObjects.Options?,
                        mapStyle: String, reducesMotion: Bool) -> Options? {
        guard let controls, let objects, hasSource(controls.sourceId) else { return nil }
        let flavor: MapFlavor = objects.dark ? .dark : .light
        return Options(
            sourceId: controls.sourceId,
            sourceLayer: controls.sourceLayer,
            dark: objects.dark,
            reducesMotion: reducesMotion,
            surfaces: surfaces(controls, mapStyle: mapStyle, flavor: flavor, seasons: objects.followsSeasons, year: objects.year),
            opacity: objects.opacity
        )
    }
}
