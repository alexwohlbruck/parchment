import Foundation

/// A booking site a place's own venue page can be stored for, by match-store provider key.
nonisolated enum VenueProvider: String, Sendable, Equatable, Hashable, CaseIterable, Codable {
    case opentable, resy, tock, sevenrooms, bookingcom, expedia, hotelscom
}

/// Who is going and when, as booking sites read it.
nonisolated struct VenuePlan: Sendable, Equatable {
    var party: Int
    /// YYYY-MM-DD
    var day: String
    /// YYYY-MM-DD, for stays.
    var checkout: String
    /// YYYY-MM-DDTHH:mm, for tables.
    var tableTime: String
}

/// `server/src/lib/place/booking/booking-venues.ts`: venue pages on booking sites, read from and written as links.
nonisolated enum VenuePages {
    static func providers(_ kind: BookingKind) -> [VenueProvider] {
        switch kind {
        case .table: [.opentable, .resy, .tock, .sevenrooms]
        case .stay: [.bookingcom, .expedia, .hotelscom]
        case .ahead: []
        }
    }

    private static let slug = "[a-z0-9][a-z0-9-]*"

    /// Ids are host-free paths, so a stored id can only ever build a link back to that provider.
    private static func idPattern(_ provider: VenueProvider) -> String {
        switch provider {
        case .opentable: "^(r/\(slug)|rid/[1-9]\\d*)$"
        case .resy: "^\(slug)/\(slug)$"
        case .tock, .sevenrooms: "^\(slug)$"
        case .bookingcom: "^[a-z]{2}/\(slug)$"
        case .expedia, .hotelscom: "^[1-9]\\d*$"
        }
    }

    private static func hostPattern(_ provider: VenueProvider) -> String {
        switch provider {
        case .opentable: "(^|\\.)opentable\\.[a-z.]+$"
        case .resy: "(^|\\.)resy\\.com$"
        case .tock: "(^|\\.)exploretock\\.com$"
        case .sevenrooms: "(^|\\.)sevenrooms\\.com$"
        case .bookingcom: "(^|\\.)booking\\.com$"
        case .expedia: "(^|\\.)expedia\\.[a-z.]+$"
        case .hotelscom: "(^|\\.)hotels\\.com$"
        }
    }

    static func isVenueId(_ provider: VenueProvider, _ id: String) -> Bool {
        RegexMatch.groups(idPattern(provider), id) != nil
    }

    private static func toURL(_ raw: String) -> URLComponents? {
        let trimmed = raw.trimmingCharacters(in: .whitespaces)
        let full = trimmed.range(of: "^https?://", options: [.regularExpression, .caseInsensitive]) != nil ? trimmed : "https://\(trimmed)"
        guard let url = URLComponents(string: full), let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https",
              url.host?.isEmpty == false else { return nil }
        return url
    }

    /// Which booking site a URL is on.
    static func provider(of raw: String) -> VenueProvider? {
        guard let host = toURL(raw)?.host?.lowercased() else { return nil }
        return VenueProvider.allCases.first { RegexMatch.groups(hostPattern($0), host) != nil }
    }

    private static func idFrom(_ provider: VenueProvider, _ url: URLComponents) -> String? {
        let path = url.path.lowercased().replacingOccurrences(of: "/+$", with: "", options: .regularExpression)
        let param = { (name: String) in url.queryItems?.first { $0.name == name }?.value }
        switch provider {
        case .opentable:
            if let rid = param("rid") ?? RegexMatch.groups("/restaurant/profile/(\\d+)", path)?[1] { return "rid/\(rid)" }
            return RegexMatch.groups("^(?:/[a-z]{2}(?:-[a-z]{2})?)?/r/([^/]+)$", path)?[1].map { "r/\($0)" }
        case .resy:
            guard let match = RegexMatch.groups("^/cities/([^/]+)/(?:venues/)?([^/]+)$", path),
                  let city = match[1], let venue = match[2], venue != "search" else { return nil }
            return "\(city)/\(venue)"
        case .tock:
            return RegexMatch.groups("^/([^/]+)", path)?[1]
        case .sevenrooms:
            return RegexMatch.groups("^/(?:reservations|explore)/([^/]+)", path)?[1]
        case .bookingcom:
            guard let match = RegexMatch.groups("^/hotel/([a-z]{2})/([^/.]+)(?:\\.[a-z-]+)?\\.html$", path),
                  let country = match[1], let name = match[2] else { return nil }
            return "\(country)/\(name)"
        case .expedia:
            return RegexMatch.groups("(?:^|[/.])h(\\d+)\\.hotel-information$", path)?[1] ?? param("hotelId")
        case .hotelscom:
            return RegexMatch.groups("^/ho(\\d+)(?:/|$)", path)?[1]
        }
    }

    /// The venue id in a page URL from that booking site, or nil when it isn't a venue page there.
    static func parse(_ provider: VenueProvider, _ raw: String) -> String? {
        guard let url = toURL(raw), self.provider(of: raw) == provider, let id = idFrom(provider, url),
              isVenueId(provider, id) else { return nil }
        return id
    }

    /// The venue's own page, with the party and dates filled in when given.
    static func pageURL(_ provider: VenueProvider, _ id: String, plan: VenuePlan? = nil) -> String? {
        guard isVenueId(provider, id) else { return nil }
        let parts = id.split(separator: "/").map(String.init)
        switch provider {
        case .opentable:
            let base = parts[0] == "rid" ? "https://www.opentable.com/restref/client/?rid=\(parts[1])" : "https://www.opentable.com/r/\(parts[1])"
            return WebLink.build(base, plan.map { [("covers", String($0.party)), ("dateTime", $0.tableTime)] } ?? [])
        case .resy:
            return WebLink.build("https://resy.com/cities/\(parts[0])/venues/\(parts[1])",
                                 plan.map { [("date", $0.day), ("seats", String($0.party))] } ?? [])
        case .tock:
            guard let plan else { return "https://www.exploretock.com/\(id)" }
            return WebLink.build("https://www.exploretock.com/\(id)/search",
                                 [("date", plan.day), ("size", String(plan.party)), ("time", String(plan.tableTime.dropFirst(11)))])
        case .sevenrooms:
            return WebLink.build("https://www.sevenrooms.com/reservations/\(id)",
                                 plan.map { [("date", $0.day), ("party_size", String($0.party))] } ?? [])
        case .bookingcom:
            return WebLink.build("https://www.booking.com/hotel/\(id).html", plan.map {
                [("checkin", $0.day), ("checkout", $0.checkout), ("group_adults", String($0.party)), ("no_rooms", "1")]
            } ?? [])
        case .expedia:
            return WebLink.build("https://www.expedia.com/h\(id).Hotel-Information",
                                 plan.map { [("chkin", $0.day), ("chkout", $0.checkout), ("rm1", "a\($0.party)")] } ?? [])
        case .hotelscom:
            return WebLink.build("https://www.hotels.com/ho\(id)/",
                                 plan.map { [("chkin", $0.day), ("chkout", $0.checkout), ("rm1", "a\($0.party)")] } ?? [])
        }
    }
}

/// `NSRegularExpression`'s first match as capture groups, index 0 being the whole match.
nonisolated enum RegexMatch {
    static func groups(_ pattern: String, _ text: String) -> [String?]? {
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        return (0..<match.numberOfRanges).map { i in Range(match.range(at: i), in: text).map { String(text[$0]) } }
    }
}
