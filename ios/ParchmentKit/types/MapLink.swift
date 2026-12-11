import Foundation

/// What `GET /places/resolve-link` read from a Google or Apple Maps link: a point, a name, or only a search text.
public nonisolated struct MapLink: Decodable, Equatable, Sendable {
    public enum Intent: String, Decodable, Sendable { case place, directions }

    public var intent: Intent
    public var lat: Double?
    public var lng: Double?
    public var name: String?
    public var query: String?

    public init(intent: Intent, lat: Double? = nil, lng: Double? = nil, name: String? = nil, query: String? = nil) {
        self.intent = intent
        self.lat = lat
        self.lng = lng
        self.name = name
        self.query = query
    }

    public var coordinates: Coordinates? {
        guard let lat, let lng else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }
}

public enum MapLinkService {
    /// Nil when the link names no place; the server follows short links, so the extension never fetches a map site.
    public static func resolve(_ url: URL, api: ApiClient) async -> MapLink? {
        try? await api.get("/places/resolve-link", query: ["url": url.absoluteString])
    }
}
