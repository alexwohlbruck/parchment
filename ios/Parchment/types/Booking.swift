import Foundation
import ParchmentKit

// Mirrors `PlaceAction` in `server/src/types/place.types.ts`, `BookingVenues` in `place-listing.types.ts` and
// `StayOffer` in `integration/stay.types.ts`.

nonisolated struct PlaceAction: Codable, Sendable, Equatable {
    enum Kind: String, Codable, Sendable {
        case reservation, delivery
    }

    var kind: Kind
    var url: String
}

nonisolated struct BookingVenues: Decodable, Sendable, Equatable {
    var venues: [VenueProvider: String] = [:]
    var unlisted: [VenueProvider] = []

    init(venues: [VenueProvider: String] = [:], unlisted: [VenueProvider] = []) {
        self.venues = venues
        self.unlisted = unlisted
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let raw = c.lenient([String: String].self, .venues) ?? [:]
        venues = Dictionary(uniqueKeysWithValues: raw.compactMap { key, id in VenueProvider(rawValue: key).map { ($0, id) } })
        unlisted = (c.lenient([String].self, .unlisted) ?? []).compactMap(VenueProvider.init(rawValue:))
    }

    private enum CodingKeys: String, CodingKey { case venues, unlisted }
}

nonisolated struct StayMoney: Codable, Sendable, Equatable {
    var amount: Double
    var currency: String
}

nonisolated struct StayOffer: Codable, Sendable, Equatable {
    var seller: String
    var logo: String?
    var official = false
    var featured = false
    var bookHere = false
    var nightly: StayMoney?
    var total: StayMoney?
    var freeCancellation = false
    var url: String

    init(seller: String, logo: String? = nil, official: Bool = false, featured: Bool = false, bookHere: Bool = false,
         nightly: StayMoney? = nil, total: StayMoney? = nil, freeCancellation: Bool = false, url: String) {
        self.seller = seller
        self.logo = logo
        self.official = official
        self.featured = featured
        self.bookHere = bookHere
        self.nightly = nightly
        self.total = total
        self.freeCancellation = freeCancellation
        self.url = url
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        seller = try c.decode(String.self, forKey: .seller)
        url = try c.decode(String.self, forKey: .url)
        logo = c.lenient(String.self, .logo)
        official = c.lenient(Bool.self, .official) ?? false
        featured = c.lenient(Bool.self, .featured) ?? false
        bookHere = c.lenient(Bool.self, .bookHere) ?? false
        nightly = c.lenient(StayMoney.self, .nightly)
        total = c.lenient(StayMoney.self, .total)
        freeCancellation = c.lenient(Bool.self, .freeCancellation) ?? false
    }
}

nonisolated struct StayOffers: Decodable, Sendable, Equatable {
    var offers: [StayOffer]

    init(offers: [StayOffer]) {
        self.offers = offers
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        offers = c.lenientArray(StayOffer.self, .offers)
    }

    private enum CodingKeys: String, CodingKey { case offers }
}

extension Place {
    /// The place's reservation and delivery pages.
    var actions: [PlaceAction] {
        (placeActions?["value"]?.arrayValue ?? []).compactMap { item in
            guard let kind = item["kind"]?.stringValue.flatMap(PlaceAction.Kind.init(rawValue:)),
                  let url = item["url"]?.stringValue else { return nil }
            return PlaceAction(kind: kind, url: url)
        }
    }
}
