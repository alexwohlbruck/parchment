/// One way a built-in layer can draw; it shows exactly one at a time (`layer-appearances.ts`).
nonisolated struct LayerAppearance: Decodable, Equatable, Sendable, Identifiable {
    struct Swatch: Decodable, Equatable, Sendable {
        var color: String
        var dash: String?
    }

    struct Legend: Decodable, Equatable, Sendable {
        var from: String
        var to: String
        var colors: [String]
    }

    var id: String
    /// The i18n key of its name.
    var name: String
    /// Child groups switched on while it is the one showing.
    var groupIds: [String]?
    var swatch: [Swatch]
    var legend: Legend?
}

/// Every built-in layer's appearances, keyed by group id.
typealias LayerAppearanceTable = [String: [LayerAppearance]]

nonisolated enum LayerAppearances {
    /// The stored choice while it still exists, else the first.
    static func resolve(_ layerId: String, stored: String?, in table: LayerAppearanceTable) -> LayerAppearance? {
        let options = table[layerId]
        return options?.first { $0.id == stored } ?? options?.first
    }

    /// Only the chosen appearance's child groups show, and only while the layer is on.
    static func groupVisibility(
        _ layerId: String,
        layerVisible: Bool,
        appearance: LayerAppearance,
        in table: LayerAppearanceTable
    ) -> [String: Bool] {
        var visibility: [String: Bool] = [:]
        for option in table[layerId] ?? [] {
            for groupId in option.groupIds ?? [] {
                visibility[groupId] = layerVisible && option.id == appearance.id
            }
        }
        return visibility
    }
}
