import Foundation
import ParchmentKit

/// `lib/place/listing-providers.ts`: names and ids for the business listings a place is matched to.
nonisolated enum ListingProviders {
    private static let names = [
        "google": "Google", "foursquare": "Foursquare", "opentable": "OpenTable", "resy": "Resy", "yelp": "Yelp",
        "tripadvisor": "Tripadvisor", "tock": "Tock", "sevenrooms": "SevenRooms", "bookingcom": "Booking.com",
        "expedia": "Expedia", "hotelscom": "Hotels.com", "liteapi": "LiteAPI", "google_hotels": "Google Hotels",
    ]

    /// Brand name for a listing provider key; unknown providers read as their capitalised key.
    static func name(_ provider: String) -> String {
        names[provider] ?? provider.capitalizedFirst
    }

    /// The OSM id the listing store keys a place by, or nil when it can't hold listings for it.
    static func placeId(_ externalIds: [String: String]) -> String? {
        guard let id = externalIds["osm"], RegexMatch.groups("^(node|way|relation)/[1-9]\\d*$", id) != nil else { return nil }
        return id
    }

    /// A listing's name, or its id read as words when the id is a page slug; nil for opaque ids.
    static func title(id: String, name: String?) -> String? {
        if let name = name?.nilIfEmpty { return name }
        let slug = id.split(separator: "/", omittingEmptySubsequences: false).last.map(String.init) ?? ""
        let isSlug = RegexMatch.groups("^[a-z][a-z0-9]*(-[a-z0-9]+)*$", slug) != nil && (slug.contains("-") || id.contains("/"))
        return isSlug ? slug.formattedWord : nil
    }
}
