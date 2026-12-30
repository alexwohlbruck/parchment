import Foundation

/// What a watch place page shows (31o), each line nil when the place doesn't say.
public nonisolated struct WatchPlacePage: Equatable, Sendable {
    /// One day of the week: its name and its hours, or *Closed*.
    public struct Day: Hashable, Sendable {
        public var day: String
        public var hours: String
        public var today: Bool
    }

    public var name: String
    /// *Cafe · 4.5 ★ · 120 ratings*.
    public var kind: String?
    /// *Open now · Closes 9 PM*, *Opens at 7 AM*, *Closed*.
    public var status: String?
    public var open: Bool?
    public var today: String?
    /// From today on; empty without a weekly schedule.
    public var week: [Day] = []
    public var address: String?
    public var phone: String?

    /// Types that say nothing a name doesn't.
    static let uninformativeTypes: Set<String> = ["place", "poi", "Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area"]
    /// The sources `GET /places/details` looks a place up in by id; anything else goes by name and point.
    static let detailSources: Set<String> = ["osm", "pelias", "google", "foursquare", "geoapify", "overture", "web"]

    /// `GET /places/details` parameters: the place's own id when it has one, else its name and point, else its point.
    public static func query(_ place: WatchPlaceRef) -> [String: String] {
        let key = place.path.map { $0.hasPrefix("/place/") ? String($0.dropFirst("/place/".count)) : $0 } ?? place.id
        let parts = key.split(separator: "/", maxSplits: 1).map(String.init)
        let point = ["lat": String(place.coordinates.lat), "lng": String(place.coordinates.lng)]
        let lookup: [String: String] = if parts.count == 2, detailSources.contains(parts[0]) {
            ["source": parts[0], "id": parts[1]]
        } else if place.frequent == nil, parts.first != "coords" {
            point.merging(["name": place.name]) { $1 }
        } else {
            point
        }
        return lookup.merging(["fields": "watch"]) { $1 }
    }

    /// The page for `place`, or only `ref`'s name while the details haven't come (or can't, offline).
    public static func make(_ ref: WatchPlaceRef, details place: WatchPlaceDetails?, now: Date = .now, deviceZone: TimeZone = .current,
                            locale: Locale = .current) -> WatchPlacePage {
        guard let place else { return WatchPlacePage(name: ref.name) }
        let hours = place.openingHours
        let status = PlaceHours.resolve(hours, timezone: place.timezone, now: now, deviceZone: deviceZone)
        let week = week(hours, timezone: place.timezone, now: now, deviceZone: deviceZone, locale: locale)
        let type = place.name == nil ? nil : place.placeType.flatMap { uninformativeTypes.contains($0) ? nil : $0.capitalizedFirst(locale) }
        let kind = [type, rating(place.ratings, locale: locale)].compactMap { $0 }.joined(separator: " · ").nilIfEmpty
        return WatchPlacePage(
            name: place.name ?? ref.name,
            kind: kind,
            status: status.map { PlaceHours.describe($0, locale: locale).line },
            open: status?.isOpen,
            today: status?.state == .open24_7 ? nil : week.first?.hours,
            week: week,
            address: address(place.address),
            phone: place.phone
        )
    }

    private static func week(_ hours: OpeningHours?, timezone: String?, now: Date, deviceZone: TimeZone, locale: Locale) -> [Day] {
        guard let hours, !hours.isOpen24_7, !hours.isPermanentlyClosed, !hours.regularHours.isEmpty else { return [] }
        let today = PlaceHours.localDayAndTime(timezone: timezone, now: now, deviceZone: deviceZone).day
        let clock = { (time: String) in TimeFormat.clock(time, omitZeroMinutes: true, locale: locale) }
        return (0..<7).map { offset in
            let day = (today + offset) % 7
            let spans = hours.regularHours.filter { $0.day == day }.sorted { $0.open < $1.open }
            let text = spans.map { "\(clock($0.open)) – \(clock($0.close))" }.joined(separator: ", ")
            return Day(day: PlaceHours.dayName(day, locale: locale), hours: text.nilIfEmpty ?? String(localized: "place.hours.closed", locale: locale),
                       today: offset == 0)
        }
    }

    private static func address(_ address: Address?) -> String? {
        guard let address else { return nil }
        let street = [address.street1, address.street2].compactMap { $0?.nilIfEmpty }.joined(separator: " ")
        return [street, address.locality ?? ""].filter { !$0.isEmpty }.joined(separator: ", ").nilIfEmpty ?? address.formatted?.nilIfEmpty
    }

    /// Ratings are stored 0–1 and shown out of 5, as the phone shows them.
    private static func rating(_ ratings: PlaceRatings?, locale: Locale) -> String? {
        guard let value = ratings?.rating.value, value > 0 else { return nil }
        let stars = (value * 5).formatted(.number.precision(.fractionLength(1)).locale(locale)) + " ★"
        guard let count = ratings?.reviewCount.map({ Int($0.value) }), count > 0 else { return stars }
        return "\(stars) · \(t("place.reviews.ratings", ["count": count], count: count))"
    }
}

nonisolated private extension String {
    func capitalizedFirst(_ locale: Locale) -> String {
        prefix(1).uppercased(with: locale) + dropFirst()
    }
}

/// Where *Save* on a place page files it (31o): Home, Work, or a plaintext collection the user can write to.
public nonisolated enum WatchSaveTarget: Hashable, Sendable {
    case frequent(String)
    case collection(id: String, name: String)
}

/// The bookmark calls *Save* makes, as the phone's `setFrequent` and *Add to collection* make them.
public nonisolated enum WatchPlaceSave {
    /// New bookmarks take Cobalt: the watch doesn't fetch the category palette the phone colours them from.
    static let colour = "cobalt"

    /// What a saved copy records: the details when they came, else what the row knew. Nil with no id to save by.
    public static func fields(_ ref: WatchPlaceRef, details place: WatchPlaceDetails?) -> [String: JSONValue]? {
        var fields: [String: JSONValue]
        if let place, !place.externalIds.isEmpty {
            let centre = place.center ?? ref.coordinates
            fields = [
                "externalIds": .object(place.externalIds.mapValues(JSONValue.string)),
                "name": .string(place.name ?? ref.name),
                "lat": .number(centre.lat), "lng": .number(centre.lng),
            ]
            if let address = place.address?.formatted { fields["address"] = .string(address) }
            if let icon = place.icon {
                fields["icon"] = .string(icon.icon)
                fields["iconPack"] = .string(icon.iconPack)
            }
        } else {
            let key = ref.path.map { $0.hasPrefix("/place/") ? String($0.dropFirst("/place/".count)) : $0 } ?? ref.id
            let parts = key.split(separator: "/", maxSplits: 1).map(String.init)
            guard ref.frequent == nil, parts.count == 2, parts[0] != "coords" else { return nil }
            fields = [
                "externalIds": .object([parts[0]: .string(parts[1])]),
                "name": .string(ref.name),
                "lat": .number(ref.coordinates.lat), "lng": .number(ref.coordinates.lng),
            ]
        }
        fields["iconColor"] = .string(colour)
        return fields
    }

    /// The body for `POST /library/bookmarks` when `existing` is nil, else for `PUT /library/bookmarks/:id`.
    public static func change(_ fields: [String: JSONValue], existing: WatchBookmark?, target: WatchSaveTarget) -> [String: JSONValue] {
        if let existing {
            switch target {
            case .frequent(let type):
                return ["frequentType": .string(type)]
            case .collection(let id, _):
                let ids = (existing.collectionIds ?? []) + [id]
                return ["collectionIds": .array(ids.uniqued().map(JSONValue.string))]
            }
        }
        var body = fields
        switch target {
        case .frequent(let type):
            body["frequentType"] = .string(type)
            body["collectionIds"] = .array([])
        case .collection(let id, _):
            body["collectionIds"] = .array([.string(id)])
        }
        return body
    }

    /// The bookmark that already holds the place: any provider id in common.
    public static func existing(_ fields: [String: JSONValue], in bookmarks: [WatchBookmark]) -> WatchBookmark? {
        guard let ids = fields["externalIds"]?.objectValue?.compactMapValues(\.stringValue) else { return nil }
        return bookmarks.first { bookmark in ids.contains { provider, id in bookmark.externalIds?[provider] == id } }
    }
}

nonisolated private extension Array where Element: Hashable {
    func uniqued() -> [Element] {
        var seen = Set<Element>()
        return filter { seen.insert($0).inserted }
    }
}
