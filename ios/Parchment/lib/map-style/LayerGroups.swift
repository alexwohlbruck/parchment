/// `layer-groups.json`: the layer ids behind each label toggle, basemap group and indoor maps.
nonisolated struct LayerGroups: Decodable, Equatable, Sendable {
    var labels: [String: [String]]
    var basemap: [String: [String]]
    var indoor: [String]

    /// The library groups that switch basemap layers, as the server's default layers ship them.
    static let defaultBasemapGroups = ["cycling": false]

    /// Each grouped layer's visibility. A layer in several groups stays hidden while any of them is off,
    /// as the web's `setLayerGroupVisibility` does.
    func visibility(labels labelSettings: [String: Bool], basemap basemapSettings: [String: Bool], indoor showsIndoor: Bool) -> [String: Bool] {
        var visible: [String: Bool] = [:]
        for (groups, settings) in [(labels, labelSettings), (basemap, basemapSettings)] {
            for (group, on) in settings {
                for id in groups[group] ?? [] { visible[id] = (visible[id] ?? true) && on }
            }
        }
        for id in indoor { visible[id] = showsIndoor }
        return visible
    }
}
