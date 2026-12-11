@preconcurrency import MapLibre

/// Answers requests for web-origin assets the app has on disk, so the first launch draws offline, and the offline
/// areas' region styles and glyphs from their files.
final class BasemapAssetTransform: NSObject, MLNOfflineStorageDelegate {
    static let shared = BasemapAssetTransform(cache: BasemapStyleService.shared.cache)

    private let cache: BasemapCache

    init(cache: BasemapCache) {
        self.cache = cache
    }

    nonisolated func offlineStorage(_ storage: MLNOfflineStorage, urlForResourceOf kind: MLNResourceKind, with url: URL) -> URL {
        if let region = RegionStyle.parse(url) { return OfflineFiles.style(region.area, region.part) }
        return cache.localFile(for: url, origins: BasemapStyleService.webOrigins)
            ?? OfflineGlyphs.localFile(for: url, origins: BasemapStyleService.webOrigins) ?? url
    }
}
