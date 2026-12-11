/// `layer-groups.json`: the layer ids behind each label toggle, basemap group and indoor maps.
nonisolated struct LayerGroups: Decodable, Equatable, Sendable {
    var labels: [String: [String]]
    /// The layers a tap opens a place from, by kind: `poi` for basemap places.
    var clickable: [String: [String]] = [:]
    var basemap: [String: [String]]
    var indoor: [String]

    init(labels: [String: [String]], clickable: [String: [String]] = [:], basemap: [String: [String]], indoor: [String]) {
        self.labels = labels
        self.clickable = clickable
        self.basemap = basemap
        self.indoor = indoor
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        labels = try c.decode([String: [String]].self, forKey: .labels)
        clickable = try c.decodeIfPresent([String: [String]].self, forKey: .clickable) ?? [:]
        basemap = try c.decode([String: [String]].self, forKey: .basemap)
        indoor = try c.decode([String].self, forKey: .indoor)
    }

    private enum CodingKeys: String, CodingKey {
        case labels, clickable, basemap, indoor
    }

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
