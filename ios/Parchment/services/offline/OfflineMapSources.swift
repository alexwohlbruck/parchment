import Foundation
import ParchmentKit

/// The inputs of `LayerOptions.build`, read from the app's own state rather than a live map: the style as the map
/// substitutes it, the sources it adds at runtime, the layers, and the font stacks of every map style.
final class OfflineMapSources {
    static let shared = OfflineMapSources()

    private let styles: BasemapStyleService
    private var fontstackCache: [String]?
    /// Portolan's index and merged tiers, fetched once a session for the transit layer's option.
    private(set) var portolan: LayerOptions.Portolan?

    init(styles: BasemapStyleService = .shared) {
        self.styles = styles
    }

    /// The options for the selected server, the light flavour (both flavours share their sources) and the standard basemap.
    func load(server: URL, settings: MapSettingsStore = .shared, layers: LayersStore = .shared) -> (options: [OfflineLayerOption], glyphs: String?) {
        guard let inputs = inputs(server: server, settings: settings, layers: layers) else { return ([], nil) }
        return (LayerOptions.build(inputs), inputs.glyphs)
    }

    func inputs(server: URL, settings: MapSettingsStore, layers: LayersStore) -> LayerOptions.Inputs? {
        var variant = settings.variant(.light)
        variant.basemap = .standard
        let drawn = OverlayLayers.drawn(layers.library)
        let overlays = styles.overlays()
        let resolved = OverlayLayers.resolve(drawn, overlays: overlays, flavor: .light, server: server)
        let selection = BasemapSelection(variant: variant, server: server, projection: .mercator, overlays: resolved)
        guard let flat = styles.style(for: selection, decks: false).flatMap(Self.parse) else { return nil }

        var styleSources = (flat["sources"]?.objectValue ?? [:]).compactMapValues(LayerOptions.StyleSource.init(json:))
        let terrain = styles.terrainControls()
        if let terrain {
            styleSources[terrain.sourceId] = LayerOptions.StyleSource(type: "raster-dem", tiles: terrain.source.tiles, maxzoom: terrain.source.maxzoom,
                                                                      tileSize: terrain.source.tileSize, encoding: terrain.source.encoding)
        }
        let mapLayers = drawn.map { layer in
            LayerOptions.MapLayer(id: layer.id, name: layer.name, icon: layer.icon, groupId: layer.groupId,
                                  showInLayerSelector: layer.showInLayerSelector,
                                  source: OverlayLayers.resolve([layer], overlays: overlays, flavor: .light, server: server).first?.configuration["source"])
        }
        let drawnIds = Set(drawn.map(\.id))
        let transit = layers.library.layers.filter { $0.type == "transit" && !drawnIds.contains($0.id) }.map { layer in
            LayerOptions.MapLayer(id: layer.id, name: layer.name, icon: layer.icon, groupId: layer.groupId,
                                  showInLayerSelector: layer.showInLayerSelector, source: nil, isTransit: true)
        }
        let groups = layers.library.groups.map { LayerOptions.Group(id: $0.id, name: $0.name, icon: $0.icon, parentGroupId: $0.parentGroupId) }
        return LayerOptions.Inputs(styleSources: styleSources, glyphs: flat["glyphs"]?.stringValue, sprite: flat["sprite"]?.stringValue,
                                   fontstacks: fontstacks(), layers: mapLayers + transit, groups: groups,
                                   terrainExtras: terrain == nil ? [] : terrainExtras(selection: selection, server: server),
                                   portolan: portolan.flatMap { $0.base == PortolanService.proxyBase() ? $0 : nil })
    }

    /// Fetches Portolan's index and merged tiers for the selected server, once; true when they changed.
    func loadPortolan() async -> Bool {
        let base = PortolanService.proxyBase()
        guard portolan?.base != base else { return false }
        async let feeds = PortolanService.regions()
        let merged = await withTaskGroup(of: MergedTier?.self) { group in
            for tier in PortolanMounts.mergedTiers { group.addTask { await PortolanService.mergedTier(tier)?.tier } }
            var tiers: [MergedTier] = []
            for await tier in group { if let tier { tiers.append(tier) } }
            return tiers.sorted { $0.tier < $1.tier }
        }
        let found = await feeds
        guard !found.isEmpty || !merged.isEmpty else { return false }
        portolan = LayerOptions.Portolan(base: base, feeds: found, merged: merged)
        return true
    }

    /// With 3D terrain the map asks for the detail tiles with the deck pieces and draws the tunnel cuts, so both are saved.
    private func terrainExtras(selection: BasemapSelection, server: URL) -> [OfflineSource] {
        guard let controls = styles.deckControls() else { return [] }
        var extras: [OfflineSource] = []
        if let decked = styles.style(for: selection, decks: true).flatMap(Self.parse),
           let detail = decked["sources"]?[controls.decks.detailSource].flatMap(LayerOptions.StyleSource.init(json:)),
           let source = LayerOptions.offlineSource(detail) {
            extras.append(source)
        }
        let cuts = StylePlaceholders.substitute(tiles: controls.tunnels.tiles, url: StylePlaceholders.tilesURL(server: server))
        if let source = LayerOptions.offlineSource(LayerOptions.StyleSource(type: "vector", tiles: [cuts], maxzoom: 14)) {
            extras.append(source)
        }
        return extras
    }

    /// Every font stack any bundled map style names, so an area's labels draw in every style. Arrays of strings in a
    /// `text-font` expression that aren't fonts (a `match` label list) are left out by the fonts the app bundles.
    func fontstacks() -> [String] {
        if let fontstackCache { return fontstackCache }
        let cache = styles.cache
        let fonts = Set(cache.bundled.flatMap { try? FileManager.default.contentsOfDirectory(atPath: $0.appending(path: "fonts").path(percentEncoded: false)) } ?? [])
        let names = (cache.cachedManifest ?? cache.bundledManifest)?.styles.values.sorted() ?? []
        var stacks: [String] = []
        for name in names {
            guard let file = cache.exportFile(name), let data = try? Data(contentsOf: file), let style = try? JSONValue(data: data) else { continue }
            for stack in LayerOptions.fontstacks(styleLayers: style["layers"]?.arrayValue ?? [])
            where !stacks.contains(stack) && stack.split(separator: ",").allSatisfy({ fonts.contains(String($0)) }) {
                stacks.append(stack)
            }
        }
        fontstackCache = stacks
        return stacks
    }

    /// The origins the app bundles assets from, whose sources no area saves.
    var bundledOrigins: [String] { BasemapStyleService.webOrigins.map { AccountId.normalize($0.absoluteString) } }

    private static func parse(_ json: String) -> JSONValue? { try? JSONValue(text: json) }
}
