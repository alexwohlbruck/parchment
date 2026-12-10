import Foundation
import ParchmentKit

/// Mirrors `ListingSummary` in `server/src/types/place-listing.types.ts`.
nonisolated struct ListingSummary: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var name: String?
    var address: String?
    /// Metres from the place being matched.
    var distance: Double?
    var url: String?
}

/// Mirrors `ProviderListing`.
nonisolated struct ProviderListing: Codable, Sendable, Equatable, Identifiable {
    var provider: String
    /// The listing the place is matched to, or nil when it has none.
    var listing: ListingSummary?
    /// A person chose this, including choosing "no listing".
    var confirmed = false
    /// Whether nearby listings can be searched for this provider.
    var searchable = false
    /// Whether the listing is set by pasting its page URL, for providers with no search to offer.
    var acceptsUrl = false

    var id: String { provider }
}

/// `services/place/listings.service.ts`: which business listing a place is matched to, for editors.
final class ListingsService {
    static let shared = ListingsService()

    private struct ListingsResponse: Decodable { var listings: [ProviderListing] }
    private struct CandidatesResponse: Decodable { var candidates: [ListingSummary] }

    private struct Correction: Encodable {
        var source = "osm"
        var id: String
        var provider: String
        var providerPlaceId: String?

        func encode(to encoder: Encoder) throws {
            var c = encoder.container(keyedBy: CodingKeys.self)
            try c.encode(source, forKey: .source)
            try c.encode(id, forKey: .id)
            try c.encode(provider, forKey: .provider)
            try c.encode(providerPlaceId, forKey: .providerPlaceId)
        }

        private enum CodingKeys: String, CodingKey { case source, id, provider, providerPlaceId }
    }

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func listings(id: String) async throws -> [ProviderListing] {
        (try await api.get("/places/listings", query: ["source": "osm", "id": id]) as ListingsResponse).listings
    }

    func candidates(id: String, provider: String, query: String) async throws -> [ListingSummary] {
        var params = ["source": "osm", "id": id, "provider": provider]
        if !query.isEmpty { params["q"] = query }
        return (try await api.get("/places/listings/candidates", query: params) as CandidatesResponse).candidates
    }

    func correct(id: String, provider: String, providerPlaceId: String?) async throws {
        _ = try await api.put("/places/listings", body: Correction(id: id, provider: provider, providerPlaceId: providerPlaceId))
    }
}
