import Foundation
import ParchmentKit

/// What the watch's map kept on disk, deleted at launch now that the watch has no map: offline packs, cached tiles and
/// the pack downloads still queued with the system.
nonisolated enum RetiredMapFiles {
    private static let downloads = "app.parchment.watchkitapp.packs"

    static func remove() {
        let caches = URL.cachesDirectory
        for url in [URL.applicationSupportDirectory.appending(path: "offline"), caches.appending(path: "map-tiles"), caches.appending(path: "map-manifest.json")] {
            try? FileManager.default.removeItem(at: url)
        }
        AppGroup.remove("offline-areas.json")
        URLSession(configuration: .background(withIdentifier: downloads)).invalidateAndCancel()
    }
}
