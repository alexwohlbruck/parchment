import Foundation
import ParchmentKit

/// A feed's per-class width and opacity matches (`modeExprs`), from its `style.json`.
nonisolated struct ModeStyle: Equatable, Sendable {
    var width: JSONValue
    var opacity: JSONValue
}

/// One ribbon layer of a feed: its spec, its class opacity before any dim, and whether it is a junction ramp.
nonisolated struct RibbonLayer: Equatable, Sendable {
    var spec: [String: JSONValue]
    var opacity: JSONValue
    var ramp: Bool

    var id: String { spec["id"]?.stringValue ?? "" }
    var filter: JSONValue? { spec["filter"] }
}

/// How a basemap variant letters the network and where it slots it.
nonisolated struct PortolanTheme: Equatable, Sendable {
    var labelFont: JSONValue
    var labelColor: JSONValue
    var labelHalo: JSONValue
    var labelHaloWidth: JSONValue
    var ferry: [String: JSONValue]
    /// The extruded buildings layer, when the basemap has one: solid ribbons go under it and ghosts over it.
    var buildings: String?
    var labelsBefore: String?
    var ghostBefore: String?
}

/// The export's `portolan-layers.json` (web `lib/transit/portolan/portolan-export.ts`).
nonisolated struct PortolanLayers: Sendable {
    let theme: PortolanTheme
    let stationSource: String
    let stopClickLayers: [String]
    let routeClickLayers: [String]
    let transitPoiLayers: [String]
    let hideTransitPoi: JSONValue?
    let occludedOpacity: Double
    private let placeholders: [String: String]
    private let feedKey: String
    private let ribbonTemplates: [JSONValue]
    private let symbolTemplates: [JSONValue]

    /// The file's layers for the basemap `variant`; nil when the file is malformed or lacks that variant.
    init?(data: Data, variant: String) {
        guard let root = (try? JSONValue(data: data))?.objectValue,
              let placeholders = root["placeholders"]?.objectValue?.compactMapValues(\.stringValue),
              let feedKey = placeholders["feed"], !feedKey.isEmpty,
              let index = root["variantThemes"]?[variant]?.numberValue.map({ Int($0) }),
              let themes = root["themes"]?.arrayValue, themes.indices.contains(index),
              let t = themes[index].objectValue,
              let labelFont = t["labelFont"], let labelColor = t["labelColor"],
              let labelHalo = t["labelHalo"], let labelHaloWidth = t["labelHaloWidth"],
              let ferry = t["ferry"]?.objectValue,
              let ribbons = root["ribbons"]?.arrayValue, let symbols = root["symbols"]?.arrayValue
        else { return nil }
        theme = PortolanTheme(
            labelFont: labelFont, labelColor: labelColor, labelHalo: labelHalo, labelHaloWidth: labelHaloWidth,
            ferry: ferry, buildings: t["buildings"]?.stringValue,
            labelsBefore: t["labelsBefore"]?.stringValue, ghostBefore: t["ghostBefore"]?.stringValue
        )
        self.placeholders = placeholders
        self.feedKey = feedKey
        ribbonTemplates = ribbons
        symbolTemplates = symbols
        stationSource = root["stationSource"]?.stringValue ?? "portolan-stations"
        stopClickLayers = root["stopClickLayers"]?.stringArrayValue ?? []
        routeClickLayers = root["routeClickLayers"]?.stringArrayValue ?? []
        transitPoiLayers = root["transitPoi"]?["layers"]?.stringArrayValue ?? []
        hideTransitPoi = root["transitPoi"]?["hide"]
        occludedOpacity = root["constants"]?["occludedOpacity"]?.numberValue ?? 0.28
    }

    /// The feed's ribbon layers in mount order, filled for `feed` and its class `style`.
    func ribbons(feed: String, style: ModeStyle) -> [RibbonLayer] {
        let values = filling([
            ("feed", .string(feed)), ("width", style.width), ("opacity", style.opacity),
            ("ferryColor", theme.ferry["color"] ?? .null), ("ferryWidth", theme.ferry["width"] ?? .null),
            ("ferryDasharray", theme.ferry["dasharray"] ?? .null), ("ferryOpacity", theme.ferry["opacity"] ?? .null),
        ])
        return ribbonTemplates.compactMap { entry in
            let filled = Self.fill(entry, values: values, feedKey: feedKey, feed: feed)
            guard let spec = filled["spec"]?.objectValue, let opacity = filled["opacity"] else { return nil }
            return RibbonLayer(spec: spec, opacity: opacity, ramp: filled["ramp"]?.boolValue ?? false)
        }
    }

    /// The station symbol layers, bottom first, lettered for this basemap.
    func symbols() -> [[String: JSONValue]] {
        let values = filling([
            ("labelFont", theme.labelFont), ("labelColor", theme.labelColor),
            ("labelHalo", theme.labelHalo), ("labelHaloWidth", theme.labelHaloWidth),
        ])
        return symbolTemplates.compactMap { Self.fill($0, values: values, feedKey: feedKey, feed: "").objectValue }
    }

    /// A filled layer spec as the text `addLayer(json:)` takes.
    static func json(_ spec: [String: JSONValue]) -> String { JSONText.string(.object(spec)) }

    /// `fillPlaceholders`: a string that is a placeholder becomes its value, and `feedKey` is replaced inside strings.
    static func fill(_ template: JSONValue, values: [String: JSONValue], feedKey: String, feed: String) -> JSONValue {
        switch template {
        case .string(let s):
            if let value = values[s] { return value }
            return s.contains(feedKey) ? .string(s.replacingOccurrences(of: feedKey, with: feed)) : template
        case .array(let items): return .array(items.map { fill($0, values: values, feedKey: feedKey, feed: feed) })
        case .object(let fields): return .object(fields.mapValues { fill($0, values: values, feedKey: feedKey, feed: feed) })
        default: return template
        }
    }

    /// Placeholder names to their values, keyed by the token the file writes for each.
    private func filling(_ pairs: [(String, JSONValue)]) -> [String: JSONValue] {
        Dictionary(pairs.compactMap { name, value in placeholders[name].map { ($0, value) } }, uniquingKeysWith: { first, _ in first })
    }
}
