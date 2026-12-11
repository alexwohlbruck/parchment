import Foundation

/// One ring of a travel-time result: its contour minus everything inside it.
nonisolated struct IsochroneBand: Equatable, Sendable {
    /// 0 is the innermost contour.
    var bucket: Int
    var durationSeconds: Double
    var durationMinutes: Double
    var geometry: IsochroneGeometry
    /// The ring alone.
    var areaSquareMeters: Double
    /// The whole contour: the ring and every band inside it.
    var reachableAreaSquareMeters: Double
    var opacity: Double
    var stops: Int?
}

/// The web's `lib/directions/isochrone.ts`: durations, opacities, and nested contours cut into bands.
nonisolated enum Isochrone {
    static let minMinutes = 5
    /// An hour is where the answer stops being a place and the compute stops being interactive.
    static let maxMinutes = 60
    static let minuteStep = 5
    static let bandCounts = [1, 3, 5]
    private static let maxOpacity = 0.5
    private static let minOpacity = 0.16

    /// Evenly spaced budgets up to `maxMinutes`, in seconds, so Barrelman can serve them from one graph search.
    static func durations(maxMinutes: Int, bands: Int) -> [Int] {
        guard bands >= 1 else { return [] }
        let step = Double(maxMinutes) / Double(bands)
        return (0..<bands).map { Int((step * Double($0 + 1) * 60).rounded()) }
    }

    /// Innermost first, from 0.5 down to 0.16.
    static func opacities(_ count: Int) -> [Double] {
        guard count >= 1 else { return [] }
        if count == 1 { return [maxOpacity] }
        return (0..<count).map { maxOpacity - Double($0) / Double(count - 1) * (maxOpacity - minOpacity) }
    }

    static func maxMinutes(for mode: IsochroneMode) -> Int {
        min(maxMinutes, mode.maxDuration / 60)
    }

    /// Drops empty contours, sorts by duration and subtracts each from the next; a failed cut keeps the whole contour.
    static func bands(_ features: [IsochroneFeature],
                      difference: ([[[[Double]]]], [[[[Double]]]]) -> [[[[Double]]]]? = PolygonClip.difference) -> [IsochroneBand] {
        let contours = features.filter { $0.geometry != nil }.sorted { $0.properties.durationSeconds < $1.properties.durationSeconds }
        let opacities = opacities(contours.count)
        var inner: [[[[Double]]]]?
        return contours.enumerated().compactMap { index, contour in
            let whole = contour.geometry!.polygons
            let ring = inner.map { difference(whole, $0) ?? whole } ?? whole
            inner = whole
            guard !ring.isEmpty else { return nil }
            return IsochroneBand(bucket: index, durationSeconds: contour.properties.durationSeconds,
                                 durationMinutes: contour.properties.durationMinutes,
                                 geometry: IsochroneGeometry(polygons: ring),
                                 areaSquareMeters: GeoArea.multiPolygon(ring),
                                 reachableAreaSquareMeters: GeoArea.multiPolygon(whole),
                                 opacity: opacities[index], stops: contour.properties.stops)
        }
    }

    /// Outermost first, so the shortest contour draws on top.
    static func drawOrder(_ bands: [IsochroneBand]) -> [IsochroneBand] {
        bands.reversed()
    }
}
