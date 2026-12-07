/// The web's `guidance-declutter.ts`: which basemap symbols give way to the road while guiding.
nonisolated enum GuidanceDeclutter {
    /// Labels a driver still reads: places, road names and shields, water.
    private static let keptSourceLayers: Set<String> = ["place", "transportation_name", "transportation", "water_name", "label"]
    /// Entrance, lift and door signs, which mark the way through a station.
    static let stationStepLayers: Set<String> = ["Fixture dots", "Fixtures", "Indoor fixtures"]

    static func hides(_ id: String, sourceLayer: String?, stationStep: Bool) -> Bool {
        guard !id.hasPrefix("guidance"), !id.hasPrefix("search-results"), !keptSourceLayers.contains(sourceLayer ?? "") else { return false }
        return !(stationStep && stationStepLayers.contains(id))
    }
}
