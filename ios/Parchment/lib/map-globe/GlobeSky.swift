import Foundation

/// The web's `GlobeSky` options (`globe-sky.ts`), as `maplibre-strategy.ts` hands them over.
nonisolated enum GlobeSky {
    struct Options: Equatable, Sendable {
        var satellite: Bool
        var hidden: Bool
        var lighting: Bool
        /// Nil follows the clock.
        var date: Date?
    }

    /// The six images in the engine's order (`MLNGlobeSkyImage`), as the export script bundles them.
    static let images = ["night-lights.webp", "milky-way.webp", "transmittance.png", "clouds.webp", "ocean-mask.webp", "moon.webp"]
        .map { "globe-sky-\($0)" }

    /// `controls.json`'s `globeSky`: the map styles whose globe floats on the page rather than in space.
    struct Controls: Decodable, Equatable, Sendable {
        var hiddenStyles: [String]

        static let none = Controls(hiddenStyles: [])

        /// Empty for an export that predates them.
        static func parse(controls data: Data) throws -> Controls {
            struct File: Decodable { var globeSky: Controls? }
            return try JSONDecoder().decode(File.self, from: data).globeSky ?? .none
        }
    }

    /// Satellite and hybrid darken the night; an engraved standard map leaves space to the page; Day & night lights
    /// the dark side; a fixed map time places the sun, a live one follows the clock.
    static func options(basemap: Basemap, mapStyle: String, dayNight: Bool, fixedTime: Date?, controls: Controls) -> Options {
        Options(
            satellite: basemap != .standard,
            hidden: basemap == .standard && controls.hiddenStyles.contains(mapStyle),
            lighting: dayNight,
            date: fixedTime
        )
    }
}
