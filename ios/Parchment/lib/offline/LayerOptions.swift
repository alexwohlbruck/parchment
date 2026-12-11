import Foundation
import ParchmentKit

/// Port of `layer-options.ts`: every choice Save an area offers, built from the map's style and layers.
nonisolated enum LayerOptions {
    static let basemapId = "basemap"
    static let terrainId = "terrain-3d"

    /// Raster zooms past these cost far more than they add on a phone screen.
    private static func maxZoom(_ kind: OfflineSourceKind) -> Int { kind == .rasterDem ? 12 : 16 }
    private static func defaultMaxZoom(_ kind: OfflineSourceKind) -> Int {
        switch kind {
        case .vector: 14
        case .raster: 16
        case .rasterDem: 12
        }
    }

    /// Hosts whose usage policies forbid saving tiles in bulk.
    nonisolated(unsafe) private static let noBulkHosts = /(^|\.)(tile\.openstreetmap\.org|arcgisonline\.com|opentopomap\.org|openrailwaymap\.org|openseamap\.org|mapbox\.com)$/
    /// Our proxies to the same providers.
    nonisolated(unsafe) private static let noBulkProxies = /\/proxy\/(esri|google)\//
    /// Latin, Greek, Cyrillic, and the punctuation and arrows labels use.
    static let glyphRanges = [0, 256, 512, 768, 1024, 8192, 8448]

    struct StyleSource: Equatable {
        var type: String
        var tiles: [String]?
        var minzoom: Double?
        var maxzoom: Double?
        var bounds: [Double]?
        var tileSize: Double?
        var encoding: String?

        init(type: String, tiles: [String]? = nil, minzoom: Double? = nil, maxzoom: Double? = nil, bounds: [Double]? = nil,
             tileSize: Double? = nil, encoding: String? = nil) {
            self.type = type
            self.tiles = tiles
            self.minzoom = minzoom
            self.maxzoom = maxzoom
            self.bounds = bounds
            self.tileSize = tileSize
            self.encoding = encoding
        }

        init?(json: JSONValue) {
            guard let type = json["type"]?.stringValue else { return nil }
            self.init(type: type, tiles: json["tiles"]?.stringArrayValue, minzoom: json["minzoom"]?.numberValue,
                      maxzoom: json["maxzoom"]?.numberValue, bounds: json["bounds"]?.arrayValue?.compactMap(\.numberValue),
                      tileSize: json["tileSize"]?.numberValue, encoding: json["encoding"]?.stringValue)
        }
    }

    /// A layer as the options see it: its row in the selector and the source its style layer draws from.
    struct MapLayer: Equatable {
        var id: String
        var name: String
        var icon: String?
        var groupId: String?
        var showInLayerSelector: Bool
        /// A style source id, or an inline source with its own `id` and `tiles`.
        var source: JSONValue?
        /// The transit layer, which brings the Portolan pyramids.
        var isTransit = false
    }

    /// Portolan's pyramids as the map mounts them: the index's feeds and the merged tiers.
    struct Portolan: Equatable {
        var base: String
        var feeds: [PortolanIndexEntry]
        var merged: [MergedTier]
    }

    struct Group: Equatable {
        var id: String
        var name: String
        var icon: String?
        var parentGroupId: String?
    }

    struct Inputs {
        var styleSources: [String: StyleSource]
        var glyphs: String?
        var sprite: String?
        var fontstacks: [String]
        var layers: [MapLayer]
        var groups: [Group]
        /// Saved with 3D terrain besides its DEM: the detail tiles with the deck pieces and the tunnel cuts.
        var terrainExtras: [OfflineSource] = []
        var portolan: Portolan?
    }

    /// `portolanOption`: every merged tier and every feed outside them, with their manifests and the index.
    static func portolanSources(_ portolan: Portolan) -> (sources: [OfflineSource], files: [String]) {
        let feedUrl = { (feed: String, file: String) in "\(portolan.base)/\(PortolanMounts.encode(feed))/\(file)" }
        func pyramid(_ tiles: String, _ maxzoom: Double?, _ bounds: [Double]?, _ files: [String]) -> OfflineSource {
            OfflineSource(kind: .vector, tiles: [tiles], minzoom: 0, maxzoom: min(Int(maxzoom ?? 15), maxZoom(.vector)),
                          bounds: bounds?.count == 4 ? OfflineBounds(west: bounds![0], south: bounds![1], east: bounds![2], north: bounds![3]) : nil,
                          files: files)
        }
        let merged = portolan.merged.map { tier in
            pyramid(PortolanMounts.tiles(proxyBase: portolan.base, feed: tier.tier, version: tier.version), Double(tier.maxzoom), tier.bounds,
                    [feedUrl(tier.tier, "tiles.json"), feedUrl(tier.tier, "style.json")])
        }
        let feeds = PortolanMounts.perFeed(portolan.feeds, merged: portolan.merged).map { feed in
            pyramid(PortolanMounts.tiles(proxyBase: portolan.base, feed: feed.feed), feed.maxzoom, feed.bounds, [feedUrl(feed.feed, "style.json")])
        }
        return (merged + feeds, ["\(portolan.base)/index.json"])
    }

    private static func allowsBulk(_ template: String) -> Bool {
        guard let match = template.firstMatch(of: /^https?:\/\/([^\/?#:]+)(?::\d+)?([^?#]*)/) else { return false }
        return String(match.1).firstMatch(of: noBulkHosts) == nil && String(match.2).firstMatch(of: noBulkProxies) == nil
    }

    static func offlineSource(_ spec: StyleSource?) -> OfflineSource? {
        guard let spec, let tiles = spec.tiles, !tiles.isEmpty, let kind = OfflineSourceKind(rawValue: spec.type),
              tiles.allSatisfy({ TileMath.isEnumerableTemplate($0) && allowsBulk($0) })
        else { return nil }
        let bounds = spec.bounds.flatMap { $0.count == 4 ? OfflineBounds(west: $0[0], south: $0[1], east: $0[2], north: $0[3]) : nil }
        return OfflineSource(kind: kind, tiles: tiles, minzoom: Int(spec.minzoom ?? 0),
                             maxzoom: min(spec.maxzoom.map(Int.init) ?? defaultMaxZoom(kind), maxZoom(kind)), bounds: bounds,
                             styleMaxzoom: spec.maxzoom.map(Int.init), tileSize: spec.tileSize.map(Int.init), encoding: spec.encoding)
    }

    private static func unique(_ sources: [OfflineSource?]) -> [OfflineSource] {
        var seen = Set<String>()
        return sources.compactMap { $0 }.filter { seen.insert($0.tiles[0]).inserted }
    }

    static func glyphFiles(_ glyphs: String?, fontstacks: [String]) -> [String] {
        guard let glyphs else { return [] }
        return fontstacks.flatMap { stack in
            glyphRanges.map { glyphs.replacingOccurrences(of: "{fontstack}", with: stack).replacingOccurrences(of: "{range}", with: "\($0)-\($0 + 255)") }
        }
    }

    static func spriteFiles(_ sprite: String?) -> [String] {
        guard let sprite else { return [] }
        return ["", "@2x"].flatMap { ["\(sprite)\($0).json", "\(sprite)\($0).png"] }
    }

    /// Every font stack a style's labels name, as the engine asks for them (`fontstacks`).
    static func fontstacks(styleLayers: [JSONValue]) -> [String] {
        var stacks: [String] = []
        func visit(_ value: JSONValue?) {
            guard let items = value?.arrayValue else { return }
            let strings = items.compactMap(\.stringValue)
            if !items.isEmpty, strings.count == items.count, strings[0] != "literal" {
                let stack = strings.joined(separator: ",")
                if !stacks.contains(stack) { stacks.append(stack) }
                return
            }
            items.forEach(visit)
        }
        for layer in styleLayers { visit(layer["layout"]?["text-font"]) }
        return stacks
    }

    private static func sourceSpec(_ layer: MapLayer, _ styleSources: [String: StyleSource]) -> StyleSource? {
        if let id = layer.source?.stringValue { return styleSources[id] }
        return layer.source.flatMap(StyleSource.init(json:))
    }

    static func build(_ input: Inputs) -> [OfflineLayerOption] {
        var layerIds = Set<String>()
        var layerTiles = Set<String>()
        for layer in input.layers {
            if let id = layer.source?.stringValue {
                layerIds.insert(id)
            } else if let source = layer.source {
                if let id = source["id"]?.stringValue { layerIds.insert(id) }
                layerTiles.formUnion(source["tiles"]?.stringArrayValue ?? [])
            }
        }
        let owned = { (template: String) in layerTiles.contains(template) || template.contains("/proxy/portolan/") }
        let styleEntries = input.styleSources.sorted { $0.key < $1.key }
            .filter { !layerIds.contains($0.key) && !($0.value.tiles ?? []).contains(where: owned) }

        var options = [OfflineLayerOption(
            id: basemapId, name: "basemap", icon: nil,
            sources: unique(styleEntries.filter { $0.value.type != "raster-dem" }.map { offlineSource($0.value) }),
            files: spriteFiles(input.sprite) + glyphFiles(input.glyphs, fontstacks: input.fontstacks),
            required: true
        )]

        let terrain = unique(styleEntries.filter { $0.value.type == "raster-dem" }.map { offlineSource($0.value) })
        if !terrain.isEmpty {
            options.append(OfflineLayerOption(id: terrainId, name: "terrain", icon: "Mountain", sources: unique(terrain + input.terrainExtras), files: []))
        }

        var children: [String: [String]] = [:]
        for group in input.groups {
            if let parent = group.parentGroupId { children[parent, default: []].append(group.id) }
        }
        func descendants(_ id: String) -> [String] { [id] + (children[id] ?? []).flatMap(descendants) }

        func add(_ id: String, _ name: String, _ icon: String?, _ members: [MapLayer]) {
            let extra = members.contains(where: \.isTransit) ? input.portolan.map(portolanSources) : nil
            let sources = unique(members.map { offlineSource(sourceSpec($0, input.styleSources)) } + (extra?.sources ?? []))
            guard !sources.isEmpty else { return }
            options.append(OfflineLayerOption(id: id, name: name, icon: icon, sources: sources, files: extra?.files ?? []))
        }
        for group in input.groups where group.parentGroupId == nil {
            let ids = Set(descendants(group.id))
            add(group.id, group.name, group.icon, input.layers.filter { $0.groupId.map(ids.contains) ?? false })
        }
        for layer in input.layers where layer.groupId == nil && layer.showInLayerSelector {
            add(layer.id, layer.name, layer.icon, [layer])
        }
        return options
    }
}
