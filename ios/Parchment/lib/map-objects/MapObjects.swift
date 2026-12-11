import Foundation

/// The 3D objects' settings, as `maplibre-strategy.ts`'s `applyObjectLayer` and `plantYear` set them.
nonisolated enum MapObjects {
    struct Options: Equatable, Sendable {
        var dark: Bool
        var followsSeasons: Bool
        /// 0-1 from January 1st in the north.
        var year: Double
        var opacity: Double
    }

    /// High summer, where plants that don't follow the seasons stay.
    static let midsummer = 182.0 / 365
    /// Latitudes nearer the equator than this stay in high summer all year.
    private static let evergreenLatitude = 27.0

    /// Objects belong to the drawn map, not to aerial imagery (`objectsShown`).
    static func shown(objects3d: Bool, basemap: Basemap) -> Bool {
        objects3d && basemap == .standard
    }

    /// Days since January 1st, in the date's own calendar.
    static func dayOfYear(_ date: Date, calendar: Calendar = .current) -> Int {
        (calendar.ordinality(of: .day, in: .year, for: date) ?? 1) - 1
    }

    /// Where the plants' year stands on a day, 0-1 from January 1st in the north, a half-year on in the south.
    static func yearAt(day: Int, lat: Double) -> Double {
        if abs(lat) < evergreenLatitude { return midsummer }
        return (Double(day) / 365 + (lat < 0 ? 0.5 : 0)).truncatingRemainder(dividingBy: 1)
    }

    static func options(flavor: MapFlavor, seasons: Bool, date: Date, latitude: Double, opacity: Double = 1) -> Options {
        Options(
            dark: flavor == .dark,
            followsSeasons: seasons,
            year: seasons ? yearAt(day: dayOfYear(date), lat: latitude) : midsummer,
            opacity: opacity
        )
    }
}
