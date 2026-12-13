import Foundation

/// `GET /tiles/raster/manifest` (31i): the current raster style version and where its tiles live.
public nonisolated struct RasterTileManifest: Codable, Equatable, Sendable {
    public var version: String
    public var variants: [String]
    public var tileSize: Int
    public var scales: [Int]
    public var minZoom: Int
    public var maxZoom: Int
    /// `{version}`, `{variant}`, `{scale}`, `{z}`, `{x}`, `{y}`; a path on the API, or an absolute URL.
    public var template: String
    /// Hex colour per variant, drawn where no tile is in memory yet.
    public var background: [String: String]
    public var attribution: String
    /// Every credit the tiles need; older servers send only `attribution`.
    public var credits: [String]?

    public init(version: String, variants: [String], tileSize: Int = 256, scales: [Int] = [1, 2], minZoom: Int = 0, maxZoom: Int = 18,
                template: String, background: [String: String] = [:], attribution: String, credits: [String]? = nil) {
        self.version = version
        self.variants = variants
        self.tileSize = tileSize
        self.scales = scales
        self.minZoom = minZoom
        self.maxZoom = maxZoom
        self.template = template
        self.background = background
        self.attribution = attribution
        self.credits = credits
    }

    /// The credits to list, one per line.
    public var creditLines: [String] {
        (credits ?? [attribution]).filter { !$0.isEmpty }
    }

    public static let path = "/tiles/raster/manifest"

    /// The watch is always dark and always draws the standard map.
    public var preferredVariant: String? {
        variants.first { $0 == "watch-dark" } ?? variants.first { $0.hasSuffix("-dark") } ?? variants.first
    }

    /// The scale closest to the screen's without going under it.
    public func scale(for screenScale: Double) -> Int {
        scales.sorted().first { Double($0) >= screenScale } ?? scales.max() ?? 1
    }

    /// The tile's URL, resolved against `base` (the manifest's own URL) when the template is a path.
    public func url(for tile: TileID, variant: String, scale: Int, base: URL) -> URL? {
        let path = template
            .replacingOccurrences(of: "{version}", with: version)
            .replacingOccurrences(of: "{variant}", with: variant)
            .replacingOccurrences(of: "{scale}", with: String(scale))
            .replacingOccurrences(of: "{z}", with: String(tile.z))
            .replacingOccurrences(of: "{x}", with: String(tile.x))
            .replacingOccurrences(of: "{y}", with: String(tile.y))
        return URL(string: path, relativeTo: base)?.absoluteURL
    }

    /// The disk cache's key, so a new version never reads an old version's file as current.
    public func cacheKey(for tile: TileID, variant: String, scale: Int) -> String {
        "\(version)/\(variant)/\(scale)/\(tile.z)/\(tile.x)/\(tile.y)"
    }
}
