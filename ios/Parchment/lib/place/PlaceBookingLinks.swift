import Foundation
import ParchmentKit

/// `lib/place/place-booking.ts`: the ways to book a place, best first, and where to order delivery from it.
nonisolated enum PlaceBookingLinks {
    enum Provider: Equatable, Hashable, Sendable {
        case venue(VenueProvider)
        /// The place's own booking page on a site we have no name for.
        case ownSite
        /// A page from the place's data on some other site, named after it.
        case other
        case googleHotels
        case search

        /// The `place.booking.providers.*` key.
        var key: String {
            switch self {
            case .venue(let provider): provider.rawValue
            case .ownSite: "venue"
            case .other: "other"
            case .googleHotels: "googleHotels"
            case .search: "search"
            }
        }
    }

    struct Link: Equatable, Hashable, Sendable {
        var provider: Provider
        var url: String
        /// The site's name, for a provider we have no name for.
        var name: String?
        /// A search on the site rather than the place's own page there.
        var search = false
    }

    struct DeliveryLink: Equatable, Sendable {
        var name: String
        var url: String
        var brand: String?
    }

    struct Target: Sendable {
        var name: String
        var tags: [String: String]
        var center: Coordinates?
        var locality: String?
        var region: String?
        var countryCode: String?
        /// Prefills party size and dates on providers that take them.
        var plan: VenuePlan?
        /// The place's own pages on booking sites, from the match store.
        var venues: [VenueProvider: String] = [:]
        /// Booking sites a person said don't list the place.
        var unlisted: [VenueProvider] = []
        var actions: [PlaceAction] = []
        /// Overrides the kind read from tags, for a place known to be bookable some other way.
        var kind: BookingKind?
    }

    private static let usStates: Set = Set(("AL AK AZ AR CA CO CT DE DC FL GA HI ID IL IN IA KS KY LA ME MD MA MI MN MS MO MT NE NV NH NJ NM " +
        "NY NC ND OH OK OR PA RI SC SD TN TX UT VT VA WA WV WI WY").split(separator: " ").map(String.init))

    static func slugify(_ text: String) -> String {
        let plain = text.decomposedStringWithCanonicalMapping.unicodeScalars
            .filter { !(0x300...0x36F).contains($0.value) }
            .map(String.init).joined().lowercased()
        return plain.replacingOccurrences(of: "[^a-z0-9]+", with: "-", options: .regularExpression)
            .replacingOccurrences(of: "^-+|-+$", with: "", options: .regularExpression)
    }

    private static func fixed5(_ value: Double) -> String {
        String(format: "%.5f", value)
    }

    static func openTableSearchURL(_ target: Target) -> String {
        var query = [("term", target.name)]
        if let center = target.center { query += [("latitude", fixed5(center.lat)), ("longitude", fixed5(center.lng))] }
        if let plan = target.plan { query += [("covers", String(plan.party)), ("dateTime", plan.tableTime)] }
        return WebLink.build("https://www.opentable.com/s", query)
    }

    private static func isInUS(_ target: Target) -> Bool {
        if let country = target.countryCode ?? target.tags["addr:country"] {
            return country.trimmingCharacters(in: .whitespaces).uppercased() == "US"
        }
        return (target.center?.lng ?? 0) < -50
    }

    /// Resy addresses its markets as `<city>-<state>`, so a search needs a US city and state code.
    static func resySearchURL(_ target: Target) -> String? {
        let state = (target.region ?? target.tags["addr:state"])?.trimmingCharacters(in: .whitespaces).uppercased() ?? ""
        let city = slugify(target.locality ?? target.tags["addr:city"] ?? "")
        guard usStates.contains(state), !city.isEmpty, isInUS(target) else { return nil }
        var query = [("query", target.name)]
        if let plan = target.plan { query += [("date", plan.day), ("seats", String(plan.party))] }
        return WebLink.build("https://resy.com/cities/\(city)-\(state.lowercased())/search", query)
    }

    private static func stayQuery(_ target: Target) -> String {
        [target.name, target.locality].compactMap { $0?.nilIfEmpty }.joined(separator: ", ")
    }

    static func bookingComSearchURL(_ target: Target) -> String {
        var query = [("ss", stayQuery(target))]
        if let plan = target.plan {
            query += [("checkin", plan.day), ("checkout", plan.checkout), ("group_adults", String(plan.party)), ("no_rooms", "1")]
        }
        return WebLink.build("https://www.booking.com/searchresults.html", query)
    }

    static func expediaSearchURL(_ target: Target) -> String {
        var query = [("destination", stayQuery(target))]
        if let plan = target.plan { query += [("startDate", plan.day), ("endDate", plan.checkout), ("adults", String(plan.party))] }
        return WebLink.build("https://www.expedia.com/Hotel-Search", query)
    }

    static func googleHotelsSearchURL(_ target: Target) -> String {
        WebLink.build("https://www.google.com/travel/search", [("q", stayQuery(target))])
    }

    static func webSearchURL(_ target: Target) -> String {
        let terms = [target.name, target.locality, "reservations"].compactMap { $0?.nilIfEmpty }.joined(separator: " ")
        return WebLink.build("https://www.google.com/search", [("q", terms)])
    }

    private static func searches(_ kind: BookingKind) -> [(Provider, (Target) -> String?)] {
        switch kind {
        case .table: [(.venue(.opentable), openTableSearchURL), (.venue(.resy), resySearchURL), (.search, webSearchURL)]
        case .stay: [(.venue(.bookingcom), bookingComSearchURL), (.venue(.expedia), expediaSearchURL), (.googleHotels, googleHotelsSearchURL)]
        case .ahead: [(.search, webSearchURL)]
        }
    }

    /// On a known site it's that site's venue page, prefilled. On any other site, the place's own tagged page is
    /// "their website", and a link from elsewhere is named after its site.
    private static func directLink(_ raw: String, _ target: Target, own: Bool) -> Link {
        if let provider = VenuePages.provider(of: raw) {
            let url = VenuePages.parse(provider, raw).flatMap { VenuePages.pageURL(provider, $0, plan: target.plan) }
            return Link(provider: .venue(provider), url: url ?? raw)
        }
        if own { return Link(provider: .ownSite, url: raw) }
        return Link(provider: .other, url: raw, name: BookingBrand.of(url: raw)?.name ?? WebLink.siteName(raw))
    }

    /// Its own pages on booking sites when any is known; otherwise searches, so a search never sits beside a real
    /// page and passes for one. Empty when it can't be booked.
    static func links(_ target: Target) -> [Link] {
        guard let kind = target.kind ?? BookingKind.of(target.tags), !target.name.trimmingCharacters(in: .whitespaces).isEmpty else { return [] }

        var links: [Link] = []
        func add(_ link: Link?) {
            guard let link, !links.contains(where: { $0.provider == link.provider && $0.name == link.name }) else { return }
            links.append(link)
        }

        for provider in VenuePages.providers(kind) {
            add(target.venues[provider].flatMap { VenuePages.pageURL(provider, $0, plan: target.plan) }.map { Link(provider: .venue(provider), url: $0) })
        }
        if let tagged = BookingKind.venueBookingURL(target.tags) { add(directLink(tagged, target, own: true)) }
        for action in target.actions where action.kind == .reservation { add(directLink(action.url, target, own: false)) }

        if !links.isEmpty { return links }

        for (provider, search) in searches(kind) {
            if case .venue(let venue) = provider, target.unlisted.contains(venue) { continue }
            add(search(target).map { Link(provider: provider, url: $0, search: true) })
        }
        return links
    }

    /// One link per delivery service.
    static func deliveryLinks(_ actions: [PlaceAction]) -> [DeliveryLink] {
        var links: [DeliveryLink] = []
        for action in actions where action.kind == .delivery {
            guard let host = URL(string: action.url)?.host()?.lowercased() else { continue }
            let brand = BookingBrand.of(url: action.url)
            let name = brand?.name ?? (host.hasPrefix("www.") ? String(host.dropFirst(4)) : host)
            if !links.contains(where: { $0.name == name }) { links.append(DeliveryLink(name: name, url: action.url, brand: brand?.key)) }
        }
        return links
    }
}
