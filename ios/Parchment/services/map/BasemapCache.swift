import Foundation
import Synchronization

/// The style export on disk: a refreshed copy in Application Support over the copy bundled with the app.
/// Both mirror the web origin's paths, so `styles/v1/<file>` and `fonts/…` resolve the same in either.
nonisolated final class BasemapCache: Sendable {
    static let stylesPath = "styles/v1"

    let root: URL
    let bundled: URL?
    /// Parsed manifests by base: the map reads them on every render, and only `commit` changes one.
    private let manifests = Mutex<[URL: StyleManifest?]>([:])

    init(root: URL, bundled: URL?) {
        self.root = root
        self.bundled = bundled
    }

    static let live = BasemapCache(
        root: URL.applicationSupportDirectory.appending(path: "basemap", directoryHint: .isDirectory),
        bundled: Bundle.main.url(forResource: "basemap", withExtension: nil)
    )

    private var etagFile: URL { root.appending(path: "manifest.etag") }

    var cachedManifest: StyleManifest? { manifest(in: root) }
    var bundledManifest: StyleManifest? { bundled.flatMap(manifest(in:)) }
    var etag: String? { try? String(contentsOf: etagFile, encoding: .utf8) }

    /// A path under the web origin, from the cache first, then the bundle.
    func localFile(_ path: String) -> URL? {
        [root, bundled].compactMap { $0?.appending(path: path) }
            .first { FileManager.default.fileExists(atPath: $0.path(percentEncoded: false)) }
    }

    /// A style-export file by name, such as `globe.<hash>.pmtiles`.
    func exportFile(_ name: String) -> URL? {
        localFile("\(Self.stylesPath)/\(name)")
    }

    /// The local copy of a URL under one of `origins`, if there is one.
    func localFile(for url: URL, origins: [URL]) -> URL? {
        guard origins.contains(where: { Self.sameOrigin($0, url) }) else { return nil }
        let path = url.path(percentEncoded: false).trimmingPrefix("/")
        return path.isEmpty ? nil : localFile(String(path))
    }

    /// The file a manifest names, by the cached manifest first, then the bundled one.
    func file(_ pick: (StyleManifest) -> String?) -> URL? {
        for manifest in [cachedManifest, bundledManifest] {
            if let name = manifest.flatMap(pick), let file = exportFile(name) { return file }
        }
        return nil
    }

    /// Moves downloaded files into the cache, then swaps in the manifest that names them.
    /// The manifest is written last and atomically, so a reader sees the old set or the new one, never half of each.
    /// A nil manifest keeps the current one.
    func commit(manifest: Data?, etag: String?, downloads: [String: URL]) throws {
        let styles = root.appending(path: Self.stylesPath, directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: styles, withIntermediateDirectories: true)
        for (name, download) in downloads {
            let destination = styles.appending(path: name)
            if FileManager.default.fileExists(atPath: destination.path(percentEncoded: false)) { continue }
            try FileManager.default.moveItem(at: download, to: destination)
        }
        guard let manifest else { return }
        let previous = cachedManifest
        try manifest.write(to: styles.appending(path: StyleManifest.fileName), options: .atomic)
        _ = manifests.withLock { $0.removeValue(forKey: root) }
        if let etag { try Data(etag.utf8).write(to: etagFile, options: .atomic) }
        prune(keeping: [previous, cachedManifest].compactMap(\.self))
    }

    /// Drops files neither the current nor the previous manifest names; a loaded style may still read the previous set.
    private func prune(keeping manifests: [StyleManifest]) {
        let styles = root.appending(path: Self.stylesPath)
        let keep = manifests.reduce(into: Set([StyleManifest.fileName])) { $0.formUnion($1.allFiles) }
        let names = (try? FileManager.default.contentsOfDirectory(atPath: styles.path(percentEncoded: false))) ?? []
        for name in names where !keep.contains(name) {
            try? FileManager.default.removeItem(at: styles.appending(path: name))
        }
    }

    private func manifest(in base: URL) -> StyleManifest? {
        if let known = manifests.withLock({ $0[base] }) { return known }
        let url = base.appending(path: "\(Self.stylesPath)/\(StyleManifest.fileName)")
        let parsed = (try? Data(contentsOf: url)).flatMap { try? StyleManifest.parse($0) }
        manifests.withLock { $0[base] = .some(parsed) }
        return parsed
    }

    private static func sameOrigin(_ a: URL, _ b: URL) -> Bool {
        a.scheme == b.scheme && a.host() == b.host() && a.port == b.port
    }
}
