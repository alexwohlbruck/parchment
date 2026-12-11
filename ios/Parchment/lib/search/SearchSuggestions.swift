import ParchmentKit

/// The pure part of `buildSearchSuggestions` (`web/src/services/search/search-suggestions.service.ts`).
nonisolated enum SearchSuggestions {
    /// In the palette's `SEARCH_GROUP_ORDER`; groups always come back in this order.
    enum Kind: String, CaseIterable, Sendable {
        case frequents, suggestedCategories, recents, brands, categories, places

        var headingKey: String { "palette.commands.search.groups.\(rawValue)" }
        var isChips: Bool { self == .suggestedCategories || self == .categories }
    }

    enum Item: Equatable, Sendable {
        case common(CommonCategory)
        case result(AutocompleteResult)
        /// A frequent place's tile (13c).
        case frequent(Bookmark)
        /// A place opened or search run before (13d).
        case recent(RecentItem)
    }

    /// The most frequents the empty query shows.
    static let frequentsLimit = 8

    struct Group: Equatable, Sendable {
        var kind: Kind
        var items: [Item]
    }

    enum SecondLine: Equatable, Sendable {
        case text(String)
        case locations(count: Double)
        case seeAllLocations
    }

    /// Frequents first, as tiles, then the category chips.
    /// Frequents first, as tiles, then the category chips, then up to 8 recents newest first.
    static func empty(frequents: [Bookmark] = [], recents: [RecentItem] = []) -> [Group] {
        let tiles = frequents.filter { $0.frequentType != nil && PlaceRoute.primaryPlaceId($0.externalIds) != nil }.prefix(frequentsLimit)
        var groups = tiles.isEmpty ? [] : [Group(kind: .frequents, items: tiles.map(Item.frequent))]
        groups.append(Group(kind: .suggestedCategories, items: CommonCategories.all.map(Item.common)))
        if !recents.isEmpty { groups.append(Group(kind: .recents, items: recents.prefix(RecentEntries.suggestionLimit).map(Item.recent))) }
        return groups
    }

    /// Server order kept within each group. `excluding` drops results whose `identity` another group already shows. A
    /// bookmark result stands for the place it saves (`bookmarkPlaceId`), and a plain hit for that place is dropped.
    /// Matching recents (up to 8) come first, and a live result for the same entity is dropped from its own group.
    static func typed(_ results: [AutocompleteResult], excluding: Set<String> = [], recents: [RecentItem] = [],
                      bookmarkPlaceId: (String) -> String? = { _ in nil }) -> [Group] {
        let shown = Array(recents.prefix(RecentEntries.suggestionLimit))
        let excluding = excluding.union(shown.map(\.identity))
        let saved = Set(results.filter { $0.type == .bookmark }.map { identity(of: $0, bookmarkPlaceId: bookmarkPlaceId) })
        var byKind: [Kind: [Item]] = shown.isEmpty ? [:] : [.recents: shown.map(Item.recent)]
        for result in results {
            let identity = identity(of: result, bookmarkPlaceId: bookmarkPlaceId)
            guard let kind = kind(of: result), !excluding.contains(identity),
                  result.type == .bookmark || !saved.contains(identity)
            else { continue }
            byKind[kind, default: []].append(.result(result))
        }
        return Kind.allCases.compactMap { kind in byKind[kind].map { Group(kind: kind, items: $0) } }
    }

    /// The entity a result stands for, shared by every group and by Recents.
    static func identity(of result: AutocompleteResult, bookmarkPlaceId: (String) -> String? = { _ in nil }) -> String {
        switch result.type {
        case .brand: "brand:\(result.brand?.brandKey ?? result.id)"
        case .category: "category:\(result.id)"
        case .bookmark: "place:\(bookmarkPlaceId(result.id) ?? result.id)"
        default: "place:\(result.id)"
        }
    }

    /// A line with a short name reads by its long name, as its bullet already shows the short one.
    static func title(_ result: AutocompleteResult) -> String {
        hasBullet(result) ? result.transitLine?.longName?.nilIfEmpty ?? result.title : result.title
    }

    static func secondLine(_ result: AutocompleteResult) -> SecondLine? {
        if result.type == .brand {
            return result.brand?.locationCount.map { .locations(count: $0) } ?? .seeAllLocations
        }
        guard let description = result.description?.nilIfEmpty else { return nil }
        let keepsTags = result.type == .transitStop || hasBullet(result)
        return !keepsTags && description.wholeMatch(of: /\S+=\S+/) != nil ? nil : .text(description)
    }

    static func iconName(_ result: AutocompleteResult) -> String {
        if let icon = result.icon?.nilIfEmpty { return icon }
        return switch result.type {
        case .brand: "Store"
        case .transitRoute: "TrainFront"
        default: "MapPin"
        }
    }

    /// The palette category the icon is coloured by.
    static func iconCategory(_ result: AutocompleteResult) -> String {
        switch result.type {
        case .brand, .transitStop: "default"
        default: result.iconCategory?.nilIfEmpty ?? "default"
        }
    }

    /// A line with a short name wears its bullet, curated at the result's point.
    static func bulletLine(_ result: AutocompleteResult) -> (line: TransitLineRef, at: Coordinates?)? {
        guard hasBullet(result), let line = result.transitLine else { return nil }
        return (line, result.lat.flatMap { lat in result.lng.map { Coordinates(lat: lat, lng: $0) } })
    }

    private static func hasBullet(_ result: AutocompleteResult) -> Bool {
        result.type == .transitRoute && result.transitLine?.shortName?.isEmpty == false
    }

    /// Current location isn't a suggestion here.
    private static func kind(of result: AutocompleteResult) -> Kind? {
        switch result.type {
        case .brand: result.brand == nil ? nil : .brands
        case .category: .categories
        case .place, .transitRoute, .transitStop, .bookmark: .places
        case .currentLocation: nil
        }
    }
}
