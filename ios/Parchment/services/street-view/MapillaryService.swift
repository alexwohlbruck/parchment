import Foundation
import ParchmentKit
import os

/// Mapillary's Graph API, called directly with the server's public client token as Mapillary JS does. The token goes
/// in the `Authorization` header, never a URL.
final class MapillaryService {
    static let shared = MapillaryService()

    enum Failure: Error, Equatable { case unavailable, offline }

    private static let log = Logger(subsystem: "app.parchment", category: "street-view")
    private static let graph: URL = {
        #if DEBUG
        if let stand = LaunchOptions.mapillaryGraph { return stand }
        #endif
        return URL(string: "https://graph.mapillary.com")!
    }()
    private static let imageFields = "id,camera_type,camera_parameters,width,height,compass_angle,computed_compass_angle,computed_rotation,"
        + "geometry,computed_geometry,captured_at,creator,sequence,is_pano,thumb_1024_url,thumb_2048_url,thumb_original_url"

    private let session: URLSession
    private var images = LRUMap<String, StreetImage>(capacity: 100)
    private var sequences = LRUMap<String, [String]>(capacity: 20)
    private var cachedToken: String?

    init(session: URLSession = .shared) {
        self.session = session
    }

    private var token: String? { LayersStore.shared.integrationConfigValue("mapillary", "accessToken") }

    /// One image's metadata.
    func image(_ id: String) async throws(Failure) -> StreetImage {
        resetOnTokenChange()
        if let cached = images.get(id) { return cached }
        let image: StreetImage = try await get(id, query: ["fields": Self.imageFields])
        images.set(id, image)
        return image
    }

    /// A sequence's image ids, in order.
    func sequence(_ id: String) async throws(Failure) -> [String] {
        resetOnTokenChange()
        if let cached = sequences.get(id) { return cached }
        struct Page: Decodable { struct Row: Decodable { var id: String }; var data: [Row] }
        let page: Page = try await get("image_ids", query: ["sequence_id": id])
        let ids = page.data.map(\.id)
        sequences.set(id, ids)
        return ids
    }

    /// Images within 30 m, for tap-to-move.
    func neighbours(around point: Coordinates) async throws(Failure) -> [StreetNeighbour] {
        struct Page: Decodable { var data: [StreetImage] }
        let page: Page = try await get("images", query: ["lat": "\(point.lat)", "lng": "\(point.lng)", "radius": "30", "limit": "30",
                                                         "fields": "id,geometry,computed_geometry,sequence"])
        return page.data.compactMap { image in image.position.map { StreetNeighbour(id: image.id, position: $0) } }
    }

    /// An image's bytes from Mapillary's signed CDN, which needs no token.
    func bytes(_ url: URL) async throws(Failure) -> Data {
        do {
            let (data, response) = try await session.data(from: url)
            guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw Failure.unavailable }
            return data
        } catch let failure as Failure {
            throw failure
        } catch {
            throw Self.failure(error)
        }
    }

    private func get<T: Decodable>(_ path: String, query: [String: String]) async throws(Failure) -> T {
        guard let token else { throw .unavailable }
        var components = URLComponents(url: Self.graph.appending(path: path), resolvingAgainstBaseURL: false)!
        components.queryItems = query.sorted { $0.key < $1.key }.map { URLQueryItem(name: $0.key, value: $0.value) }
        var request = URLRequest(url: components.url!)
        request.setValue("OAuth \(token)", forHTTPHeaderField: "Authorization")
        let data: Data, response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            throw Self.failure(error)
        }
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        if status == 401 || status == 403 { Self.log.error("Mapillary refused the server's token (\(status))") }
        guard status == 200, let decoded = try? JSONDecoder().decode(T.self, from: data) else { throw .unavailable }
        return decoded
    }

    private func resetOnTokenChange() {
        guard token != cachedToken else { return }
        cachedToken = token
        images.removeAll()
        sequences.removeAll()
    }

    private static func failure(_ error: Error) -> Failure {
        let kind = NetworkErrorKind.classify(error, pathSatisfied: ConnectivityService.shared.pathSatisfied)
        return kind.isRetriable ? .offline : .unavailable
    }
}
