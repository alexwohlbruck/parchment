import Foundation
import ParchmentKit

/// `services/place/booking.service.ts`: a place's known booking pages and its hotel prices.
final class BookingService {
    static let shared = BookingService()

    struct StayQuery: Equatable, Sendable {
        var id: String
        var checkin: String
        var checkout: String
        var adults: Int
        var currency: String
        var nationality: String
    }

    private struct StayOffersResponse: Decodable {
        var offers: StayOffers?
    }

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func venues(id: String) async throws -> BookingVenues {
        try await api.get("/places/booking-venues", query: ["source": "osm", "id": id])
    }

    func stayOffers(_ query: StayQuery) async throws -> StayOffers? {
        let response: StayOffersResponse = try await api.get("/places/stay-offers", query: [
            "source": "osm", "id": query.id, "checkin": query.checkin, "checkout": query.checkout,
            "adults": String(query.adults), "currency": query.currency, "nationality": query.nationality,
        ], timeout: 30)
        return response.offers
    }
}
