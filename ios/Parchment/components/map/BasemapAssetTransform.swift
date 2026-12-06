@preconcurrency import MapLibre

/// Answers requests for web-origin assets the app has on disk, so the first launch draws offline.
final class BasemapAssetTransform: NSObject, MLNOfflineStorageDelegate {
    static let shared = BasemapAssetTransform(cache: BasemapStyleService.shared.cache)

    private let cache: BasemapCache

    init(cache: BasemapCache) {
        self.cache = cache
    }

    nonisolated func offlineStorage(_ storage: MLNOfflineStorage, urlForResourceOf kind: MLNResourceKind, with url: URL) -> URL {
        cache.localFile(for: url, origins: BasemapStyleService.webOrigins) ?? url
    }
}
