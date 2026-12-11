import Foundation
import ParchmentKit

/// A search the user ran (`RecentSearchEntry`), kept as its raw JSON so fields this app doesn't read survive a rewrite.
nonisolated struct RecentSearchEntry: Equatable, Sendable {
    enum Kind: String, Sendable { case text, category, brand, ask }

    var row: [String: JSONValue]

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["query"]?.stringValue != nil, row["at"]?.numberValue != nil else { return nil }
        self.row = row
    }

    init(_ fields: [String: JSONValue]) { row = fields }

    var query: String { row["query"]?.stringValue ?? "" }
    var at: Double { row["at"]?.numberValue ?? 0 }
    var kind: Kind? { row["kind"]?.stringValue.flatMap(Kind.init) }
    var categoryId: String? { row["categoryId"]?.stringValue }
    var brandKey: String? { row["brandKey"]?.stringValue }
    var brandName: String? { row["brandName"]?.stringValue }
    var brandLogoUrl: String? { row["brandLogoUrl"]?.stringValue }
    var iconName: String? { row["iconName"]?.stringValue }
    var iconPack: IconPack? { row["iconPack"]?.stringValue.flatMap(IconPack.init) }
    var iconCategory: String? { row["iconCategory"]?.stringValue }

    /// `recentSearchIdentity`.
    var identity: String {
        if kind == .category, let categoryId { return "category:\(categoryId)" }
        if kind == .brand, let brandKey { return "brand:\(brandKey)" }
        let folded = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return kind == .ask ? "ask:\(folded)" : "text:\(folded)"
    }
}

/// A route bullet a transit line wears (`RouteBulletStyle`).
nonisolated struct RecentBullet: Equatable, Sendable {
    var label: String
    var color: String?
    var textColor: String?
}

/// A place the user opened (`RecentPlaceEntry`), kept as its raw JSON.
nonisolated struct RecentPlaceEntry: Equatable, Sendable {
    var row: [String: JSONValue]

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil, row["at"]?.numberValue != nil else { return nil }
        self.row = row
    }

    init(_ fields: [String: JSONValue]) { row = fields }

    var id: String { row["id"]?.stringValue ?? "" }
    var title: String { row["title"]?.stringValue ?? "" }
    var subtitle: String? { row["subtitle"]?.stringValue }
    var icon: String? { row["icon"]?.stringValue }
    var iconPack: IconPack? { row["iconPack"]?.stringValue.flatMap(IconPack.init) }
    var category: String? { row["category"]?.stringValue }
    var lat: Double? { row["lat"]?.numberValue }
    var lng: Double? { row["lng"]?.numberValue }
    var at: Double { row["at"]?.numberValue ?? 0 }
    var bullet: RecentBullet? {
        guard let label = row["bullet"]?["label"]?.stringValue else { return nil }
        return RecentBullet(label: label, color: row["bullet"]?["color"]?.stringValue, textColor: row["bullet"]?["textColor"]?.stringValue)
    }
    var isTransitLine: Bool { id.hasPrefix("transit-route/") }

    /// `recentPlaceIdentity`.
    var identity: String { "place:\(id)" }

    var coordinates: Coordinates? {
        guard let lat, let lng, lat.isFinite, lng.isFinite else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }
}

/// `recent-entries.ts`, `recent-subtitle.ts` and `recent-place-markers.ts`.
nonisolated enum RecentEntries {
    static let cap = 100
    static let markerLimit = 15
    static let suggestionLimit = 8

    /// `toRecentPlaceEntry`: the name, else the address, else the point, else `untitled`.
    static func placeEntry(_ place: Place, untitled: String, at: Date = .now) -> RecentPlaceEntry? {
        guard !place.id.isEmpty else { return nil }
        let named = place.name?.value.nilIfEmpty
        let address = PlaceDetails.formatAddress(place.address?.value).nilIfEmpty
        let center = place.geometry?.value.center
        let point = center.flatMap { $0.lat.isFinite && $0.lng.isFinite ? String(format: "%.4f, %.4f", $0.lat, $0.lng) : nil }
        var row: [String: JSONValue] = [
            "id": .string(place.id), "title": .string(named ?? address ?? point ?? untitled),
            "at": .number((at.timeIntervalSince1970 * 1000).rounded()),
        ]
        let subtitle = named != nil ? address : place.description?.value.nilIfEmpty
        if let subtitle { row["subtitle"] = .string(subtitle) }
        if let icon = place.icon {
            row["icon"] = .string(icon.icon)
            row["iconPack"] = .string(icon.iconPack)
            row["category"] = .string(icon.category)
        }
        if let center {
            row["lat"] = .number(center.lat)
            row["lng"] = .number(center.lng)
        }
        return RecentPlaceEntry(row)
    }

    /// `recentSubtitle`: the subtitle, then the relative time.
    static func subtitle(_ subtitle: String?, at: Double, relative: (Date) -> String) -> String {
        [subtitle?.nilIfEmpty, at > 0 ? relative(Date(timeIntervalSince1970: at / 1000)) : nil].compactMap { $0 }.joined(separator: " · ")
    }

    /// `"osm/node/1"` → `["osm": "node/1"]` (`placeIdExternalIds`).
    static func externalIds(placeId: String) -> [String: String] {
        guard let slash = placeId.firstIndex(of: "/"), slash > placeId.startIndex else { return [:] }
        return [String(placeId[..<slash]): String(placeId[placeId.index(after: slash)...])]
    }

    /// `selectRecentPlaceMarkers`: newest first, at most 15, leaving out transit lines, places without a point, the
    /// place that's open and anything already saved.
    static func markers(_ entries: [RecentPlaceEntry], saved: [[String: String]], selectedId: String?,
                        limit: Int = markerLimit) -> [RecentPlaceEntry] {
        var result: [RecentPlaceEntry] = []
        for entry in entries {
            if result.count >= limit { break }
            guard !entry.isTransitLine, entry.coordinates != nil, entry.id != selectedId else { continue }
            let ids = externalIds(placeId: entry.id)
            if saved.contains(where: { ExternalIds.isSamePlace(ids, $0) }) { continue }
            result.append(entry)
        }
        return result
    }

    /// `recentPlaceIcon`: its own icon, else `History`.
    static func icon(_ entry: RecentPlaceEntry) -> (name: String, pack: IconPack) {
        entry.icon.map { ($0, entry.iconPack ?? .lucide) } ?? ("History", .lucide)
    }
}

/// One kind's list as the blob holds it (`createRecentsStore`): oldest → newest, unique by identity, capped.
nonisolated struct RecentsList<Entry: Equatable & Sendable>: Equatable, Sendable {
    var entries: [Entry] = []
    let identity: @Sendable (Entry) -> String
    let cap: Int

    static func == (a: RecentsList, b: RecentsList) -> Bool { a.entries == b.entries }

    /// Newest first, as the UI lists them.
    var newestFirst: [Entry] { entries.reversed() }

    /// The server's entries, then any recorded here before the load; the last occurrence of an identity wins its
    /// payload and position, and the newest `cap` stay.
    func merged(server: [Entry]) -> RecentsList {
        var copy = self
        copy.entries = capped(deduped(server + entries))
        return copy
    }

    func recording(_ entry: Entry) -> RecentsList {
        var copy = self
        let id = identity(entry)
        copy.entries.removeAll { identity($0) == id }
        copy.entries.append(entry)
        copy.entries = capped(copy.entries)
        return copy
    }

    func retaining(_ keep: (Entry) -> Bool) -> RecentsList {
        var copy = self
        copy.entries = entries.filter(keep)
        return copy
    }

    private func deduped(_ list: [Entry]) -> [Entry] {
        var last: [String: Int] = [:]
        for (index, entry) in list.enumerated() { last[identity(entry)] = index }
        return list.enumerated().filter { last[identity($0.element)] == $0.offset }.map(\.element)
    }

    private func capped(_ list: [Entry]) -> [Entry] {
        list.count > cap ? Array(list.suffix(cap)) : list
    }
}

/// One recent, place or search, merged into a single list newest first.
nonisolated enum RecentItem: Identifiable, Equatable, Sendable {
    case search(RecentSearchEntry)
    case place(RecentPlaceEntry)

    var id: String { identity }

    var identity: String {
        switch self {
        case .search(let entry): entry.identity
        case .place(let entry): entry.identity
        }
    }

    var at: Double {
        switch self {
        case .search(let entry): entry.at
        case .place(let entry): entry.at
        }
    }

    var label: String {
        switch self {
        case .search(let entry): entry.query
        case .place(let entry): entry.title
        }
    }

    /// Places and searches newest first.
    static func merged(searches: [RecentSearchEntry], places: [RecentPlaceEntry]) -> [RecentItem] {
        (searches.map(RecentItem.search) + places.map(RecentItem.place)).sorted { $0.at > $1.at }
    }

    /// The Recents group for a typed query: a label that contains it but isn't it, ignoring case.
    static func matching(_ query: String, searches: [RecentSearchEntry], places: [RecentPlaceEntry]) -> [RecentItem] {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        func matches(_ label: String?) -> Bool {
            guard let label = label?.lowercased() else { return false }
            return label.contains(q) && label != q
        }
        return merged(searches: searches.filter { matches($0.query) },
                      places: places.filter { matches($0.title) || matches($0.subtitle) })
    }
}

