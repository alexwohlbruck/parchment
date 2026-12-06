import UIKit

/// Remote images through a disk-backed URL cache and an in-memory cache of decoded images, so a scrolling
/// strip doesn't download or decode the same photo twice.
final class ImageLoader {
    static let shared = ImageLoader()

    private let session: URLSession
    private let images = NSCache<NSURL, UIImage>()

    init() {
        let configuration = URLSessionConfiguration.default
        configuration.urlCache = URLCache(memoryCapacity: 20 << 20, diskCapacity: 200 << 20)
        configuration.requestCachePolicy = .returnCacheDataElseLoad
        session = URLSession(configuration: configuration)
        images.totalCostLimit = 100 << 20
    }

    /// Vector images are drawn at this size, enough for a logo tile.
    private static let svgSize = CGSize(width: 192, height: 192)

    func cached(_ url: URL) -> UIImage? {
        images.object(forKey: url as NSURL)
    }

    func image(_ url: URL) async throws -> UIImage {
        if let image = cached(url) { return image }
        let (data, response) = try await session.data(from: url)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) { throw URLError(.badServerResponse) }
        if response.mimeType == "image/svg+xml" {
            let image = try await SVGRasterizer.image(data, size: Self.svgSize)
            images.setObject(image, forKey: url as NSURL, cost: data.count)
            return image
        }
        guard let image = await Task.detached(operation: { UIImage(data: data)?.preparingForDisplay() }).value
        else { throw URLError(.cannotDecodeContentData) }
        images.setObject(image, forKey: url as NSURL, cost: data.count)
        return image
    }
}
