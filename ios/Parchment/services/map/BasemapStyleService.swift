import Foundation
import ParchmentKit

/// Which basemap to draw, and from which server.
struct BasemapSelection: Equatable {
    var variant: StyleVariant
    var server: URL
    var projection: MapProjection
    /// The aerial imagery under Hybrid and Aerial, top first.
    var imagery: [ImagerySource] = []
    var overlays: [OverlayLayer] = []

    var webOrigin: URL { ServerPreset.webOrigin(for: server) }

    /// What needs a style load to change: everything but the overlays' visibility, which toggles in place.
    var loaded: BasemapSelection {
        var selection = self
        selection.overlays = overlays.map { OverlayLayer(id: $0.id, configuration: $0.configuration, visible: false) }
        return selection
    }
}

/// Delivers the web's exported styles: from the refreshed cache, else the bundle, with origins filled in.
final class BasemapStyleService {
    static let shared = BasemapStyleService()

    let cache: BasemapCache
    private let session: URLSession
    private var refreshing: Task<Void, Never>?
    private var overlaysCache: (file: URL, overlays: [String: [String: JSONValue]])?
    private var portolanFile: URL?
    private var portolanData: Data?

    init(cache: BasemapCache = .live, session: URLSession = .shared) {
        self.cache = cache
        self.session = session
    }

    /// Every origin the app may load map assets from.
    nonisolated static let webOrigins = ServerPreset.allCases.map(\.webOrigin)

    /// The style JSON ready for the engine, or nil when neither copy has the variant. `decks` asks the
    /// detail tiles for the deck pieces, which only a style built with them loads reliably.
    func style(for selection: BasemapSelection, decks: Bool) -> String? {
        guard let file = cache.file({ $0.styles[selection.variant.key] }),
              let raw = try? String(contentsOf: file, encoding: .utf8)
        else { return nil }
        let style = StylePlaceholders.substitute(
            raw,
            tiles: StylePlaceholders.tilesURL(server: selection.server),
            assets: selection.webOrigin,
            localFile: cache.localFile
        )
        let decked = deckControls().map { Decks3d.style(style, controls: $0.decks, wanted: decks) } ?? style
        return selection.projection.applied(to: Self.layered(decked, selection: selection))
    }

    /// The imagery under everything for Hybrid and Aerial, and the overlays at their slots.
    private static func layered(_ styleJSON: String, selection: BasemapSelection) -> String {
        let imagery = selection.variant.basemap == .standard ? [] : selection.imagery
        guard !imagery.isEmpty || !selection.overlays.isEmpty,
              var style = (try? JSONSerialization.jsonObject(with: Data(styleJSON.utf8))) as? [String: Any]
        else { return styleJSON }
        ImageryStack.insert(imagery, into: &style)
        OverlayLayers.insert(selection.overlays, into: &style)
        guard let data = try? JSONSerialization.data(withJSONObject: style) else { return styleJSON }
        return String(decoding: data, as: UTF8.self)
    }

    /// The map styles by their proper names, in the export's order (`MAP_STYLE_NAMES`).
    func styleNames() -> [(id: String, name: String)] {
        guard let file = cache.file({ _ in StyleManifest.fileName }), let data = try? Data(contentsOf: file) else { return [] }
        return StyleManifest.orderedStyleNames(data)
    }

    /// Whether the export has this variant, in the cache or the bundle.
    func hasStyle(_ variant: StyleVariant) -> Bool {
        cache.file { $0.styles[variant.key] } != nil
    }

    /// `overlays.json`: each template layer's configuration in both flavors, keyed by template id.
    func overlays() -> [String: [String: JSONValue]] {
        guard let file = cache.file(\.overlaysFile) else { return [:] }
        if let overlaysCache, overlaysCache.file == file { return overlaysCache.overlays }
        let overlays = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode([String: [String: JSONValue]].self, from: $0) } ?? [:]
        overlaysCache = (file, overlays)
        return overlays
    }

    func layerGroups() -> LayerGroups? {
        guard let file = cache.file(\.layerGroupsFile), let data = try? Data(contentsOf: file) else { return nil }
        return try? JSONDecoder().decode(LayerGroups.self, from: data)
    }

    /// The POI badge colours by flavour, then category (`poi-badge-colors.json`).
    func poiBadgeColors() -> [String: [String: PoiBadgeColors]] {
        guard let file = cache.file({ $0.files["poi-badge-colors.json"] }), let data = try? Data(contentsOf: file) else { return [:] }
        return (try? JSONDecoder().decode([String: [String: PoiBadgeColors]].self, from: data)) ?? [:]
    }

    /// The transit network's layers for a basemap variant (15e), parsed once per export.
    func portolanLayers(variant: String) -> PortolanLayers? {
        guard let file = cache.file({ $0.files["portolan-layers.json"] }) else { return nil }
        if portolanFile != file { portolanData = try? Data(contentsOf: file); portolanFile = file }
        return portolanData.flatMap { PortolanLayers(data: $0, variant: variant) }
    }

    func poiBadgeMetrics() -> PoiBadgeMetrics {
        guard let file = cache.file({ $0.files["poi-badge-metrics.json"] }), let data = try? Data(contentsOf: file) else { return .fallback }
        return (try? JSONDecoder().decode(PoiBadgeMetrics.self, from: data)) ?? .fallback
    }

    func terrainControls() -> TerrainControls? {
        controls().flatMap { try? TerrainControls.parse(controls: $0) }
    }

    func globeSkyControls() -> GlobeSky.Controls {
        controls().flatMap { try? GlobeSky.Controls.parse(controls: $0) } ?? .none
    }

    func deckControls() -> DeckControls? {
        controls().flatMap { try? DeckControls.parse(controls: $0) }
    }

    func landmarkControls() -> Landmarks.Controls? {
        controls().flatMap { try? Landmarks.Controls.parse(controls: $0) }
    }

    func buildingControls() -> BuildingControls? {
        controls().flatMap { try? BuildingControls.parse(controls: $0) }
    }

    func shadingControls() -> ShadingControls? {
        controls().flatMap { try? ShadingControls.parse(controls: $0) }
    }

    func layerAppearances() -> LayerAppearanceTable {
        controls().flatMap { try? LayerAppearanceControls.parse(controls: $0).table } ?? [:]
    }

    func appearancePreviewPaths() -> [LayerAppearanceControls.PreviewPath] {
        controls().flatMap { try? LayerAppearanceControls.parse(controls: $0).paths } ?? []
    }

    func temporalLayers() -> [TemporalLayer] {
        controls().flatMap { try? LayerAppearanceControls.parse(controls: $0).temporalLayers } ?? []
    }

    func isolatedCollisionLayers() -> [String] {
        controls().flatMap { try? IsolatedCollision.layers(controls: $0) } ?? []
    }

    /// `settings-index.json`: every settings page's sections and items, for search.
    func settingsIndex() -> [SettingsIndexPage] {
        decode(\.settingsIndexFile) ?? []
    }

    /// `gridded-cities.json`: the cities whose street grids rotation can snap to.
    func griddedCities() -> [GriddedCity] {
        decode(\.griddedCitiesFile) ?? []
    }

    private func decode<Value: Decodable>(_ file: (StyleManifest) -> String?) -> Value? {
        cache.file(file).flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONDecoder().decode(Value.self, from: $0) }
    }

    private func controls() -> Data? {
        cache.file(\.controlsFile).flatMap { try? Data(contentsOf: $0) }
    }

    /// Checks the manifest and caches any changed files for this variant, for the next style load.
    func refresh(for selection: BasemapSelection) {
        guard refreshing == nil else { return }
        refreshing = Task {
            defer { refreshing = nil }
            try? await update(variant: selection.variant, origin: selection.webOrigin)
        }
    }

    func update(variant: StyleVariant, origin: URL) async throws {
        let stylesURL = origin.appending(path: BasemapCache.stylesPath)
        var request = URLRequest(url: stylesURL.appending(path: StyleManifest.fileName))
        request.cachePolicy = .reloadIgnoringLocalCacheData
        let cached = cache.cachedManifest
        if cached != nil, let etag = cache.etag { request.setValue(etag, forHTTPHeaderField: "If-None-Match") }

        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { return }
        let manifestData: Data?
        let manifest: StyleManifest
        switch http.statusCode {
        case 304:
            guard let cached else { return }
            manifestData = nil
            manifest = cached
        case 200:
            // An HTML fallback page or a newer schema leaves the current copy in use, as a 404 does.
            guard let parsed = try? StyleManifest.parse(data) else { return }
            manifestData = data
            manifest = parsed
        default:
            return
        }

        guard let names = manifest.files(for: variant) else { return }
        let missing = names.filter { cache.exportFile($0) == nil }
        if manifestData == nil && missing.isEmpty { return }

        var downloads: [String: URL] = [:]
        for name in missing {
            let (file, response) = try await session.download(from: stylesURL.appending(path: name))
            guard (response as? HTTPURLResponse)?.statusCode == 200 else { return }
            downloads[name] = file
        }
        try cache.commit(manifest: manifestData, etag: http.value(forHTTPHeaderField: "ETag"), downloads: downloads)
    }
}
