import CoreGraphics
import Foundation
import ImageIO

/// Where raster tiles come from: the API's manifest, or (in development) any manifest URL with the same shape.
public nonisolated struct RasterTileSource: Sendable, Equatable {
    public var manifestURL: URL
    /// Sent only to the API's own host, never to another tile server.
    public var token: String?

    public init(manifestURL: URL, token: String?) {
        self.manifestURL = manifestURL
        self.token = token
    }

    public static func api(_ base: URL, token: String?) -> RasterTileSource {
        RasterTileSource(manifestURL: base.appendingPathComponent(RasterTileManifest.path), token: token)
    }
}

public nonisolated enum RasterTileError: Error, Equatable {
    case status(Int)
    case retryAfter(TimeInterval)
    case undecodable
}

/// Fetches, caches and decodes the watch map's raster tiles (31i). Decoding happens here, off the main thread, so the
/// map only ever draws images that are ready.
public actor RasterTileLoader {
    public let manifest: RasterTileManifest
    public let variant: String
    public let scale: Int
    private let source: RasterTileSource
    private let session: URLSession
    private let disk: TileDiskCache

    public init(manifest: RasterTileManifest, variant: String, scale: Int, source: RasterTileSource, session: URLSession, disk: TileDiskCache) {
        self.manifest = manifest
        self.variant = variant
        self.scale = scale
        self.source = source
        self.session = session
        self.disk = disk
    }

    public static func session() -> URLSession {
        let configuration = URLSessionConfiguration.default
        configuration.httpMaximumConnectionsPerHost = TileFetchQueue.concurrency
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.urlCache = nil
        configuration.timeoutIntervalForRequest = 15
        return URLSession(configuration: configuration)
    }

    public static func manifest(from source: RasterTileSource, session: URLSession) async throws -> RasterTileManifest {
        let (data, response) = try await session.data(for: request(source.manifestURL, source: source))
        try check(response)
        return try JSONDecoder().decode(RasterTileManifest.self, from: data)
    }

    /// A tile from disk, decoded, and whether it's the current version.
    public func cached(_ tile: TileID) async -> (image: CGImage, isCurrent: Bool)? {
        guard let hit = await disk.read(slot: slot(tile), version: manifest.version), let image = Self.decode(hit.data) else { return nil }
        return (image, hit.isCurrent)
    }

    public func fetch(_ tile: TileID) async throws -> CGImage {
        guard let url = manifest.url(for: tile, variant: variant, scale: scale, base: source.manifestURL) else { throw RasterTileError.status(400) }
        var request = Self.request(url, source: source)
        request.setValue(Self.accept, forHTTPHeaderField: "Accept")
        let (data, response) = try await session.data(for: request)
        try Self.check(response)
        guard let image = Self.decode(data) else { throw RasterTileError.undecodable }
        await disk.write(data, slot: slot(tile), version: manifest.version)
        return image
    }

    private func slot(_ tile: TileID) -> String {
        "\(variant)/\(scale)/\(tile.z)/\(tile.x)/\(tile.y)"
    }

    private static func request(_ url: URL, source: RasterTileSource) -> URLRequest {
        var request = URLRequest(url: url)
        if let token = source.token, url.host == source.manifestURL.host, url.port == source.manifestURL.port {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        return request
    }

    private static func check(_ response: URLResponse) throws {
        guard let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) else { return }
        if [429, 503].contains(http.statusCode) {
            throw RasterTileError.retryAfter(http.value(forHTTPHeaderField: "Retry-After").flatMap(TimeInterval.init) ?? TileFetchQueue.retryDelay)
        }
        throw RasterTileError.status(http.statusCode)
    }

    /// watchOS's ImageIO has no WebP decoder, so the watch asks for PNG.
    static let accept: String = {
        let types = CGImageSourceCopyTypeIdentifiers() as? [String] ?? []
        return types.contains("org.webmproject.webp") ? "image/webp,image/png" : "image/png"
    }()

    /// Decodes now rather than on first draw, so drawing never decodes.
    static func decode(_ data: Data) -> CGImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(source, 0, [kCGImageSourceShouldCacheImmediately: true] as CFDictionary)
    }
}
