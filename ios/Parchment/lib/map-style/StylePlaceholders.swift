import Foundation

/// Fills in the origins the style export leaves as `{{tiles}}` and `{{assets}}`.
nonisolated enum StylePlaceholders {
    static let tiles = "{{tiles}}"
    static let assets = "{{assets}}"

    /// The tile proxy every `{{tiles}}` URL is served from.
    static func tilesURL(server: URL) -> URL {
        server.appending(path: "proxy/barrelman")
    }

    /// `localFile` maps a path under the web origin to a file on disk. PMTiles archives it
    /// finds are read straight from disk, since the engine reads them in byte ranges.
    static func substitute(
        _ style: String,
        tiles: URL,
        assets: URL,
        localFile: (String) -> URL? = { _ in nil }
    ) -> String {
        let archive = /pmtiles:\/\/\{\{assets\}\}\/([^"]+)/
        let local = style.replacing(archive) { match in
            localFile(String(match.1)).map { "pmtiles://\($0.absoluteString)" } ?? String(match.0)
        }
        return substitute(tiles: local, url: tiles)
            .replacingOccurrences(of: Self.assets, with: trimmed(assets))
    }

    static func substitute(tiles template: String, url tiles: URL) -> String {
        template.replacingOccurrences(of: Self.tiles, with: trimmed(tiles))
    }

    private static func trimmed(_ url: URL) -> String {
        var string = url.absoluteString
        while string.hasSuffix("/") { string.removeLast() }
        return string
    }
}
