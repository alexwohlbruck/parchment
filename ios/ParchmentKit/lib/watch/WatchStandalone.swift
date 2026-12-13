import Foundation

/// The watch on its own (31j): the Library's plaintext rows as watch places, and one context from what the server, the
/// phone and the watch itself know.
public nonisolated enum WatchStandalone {
    /// The icons a saved station or stop wears, as the phone's snapshot reads them.
    static let stopIcons: Set<String> = ["bus", "rail", "rail-light", "rail-metro", "ferry", "Bus", "TrainFront", "TramFront", "Ship"]
    static let frequentOrder = ["home", "work", "school"]

    /// Frequents in Home, Work, School order, then saved places and the stops among them. `label` names a canonical
    /// frequent; a custom one keeps its own name.
    public static func places(bookmarks: [WatchBookmark], frequents: [WatchBookmark], label: (String) -> String)
        -> (frequents: [WatchContext.Place], favourites: [WatchContext.Place], stops: [WatchContext.Stop]) {
        let frequentIds = Set(frequents.map(\.id))
        let ordered = frequents.stableSorted { rank($0.frequentType) < rank($1.frequentType) }
        let frequentPlaces = ordered.compactMap { bookmark -> WatchContext.Place? in
            guard let point = coordinates(bookmark), let type = bookmark.frequentType else { return nil }
            let kind = WatchContext.Place.Kind(rawValue: type) ?? .custom
            return WatchContext.Place(id: bookmark.id, kind: kind, name: kind == .custom ? bookmark.name : label(type), coordinates: point,
                                      path: path(bookmark, point))
        }
        let saved = bookmarks.filter { $0.frequentType == nil && !frequentIds.contains($0.id) }
        let favourites = saved.compactMap(place)
        let stops = saved.compactMap { bookmark -> WatchContext.Stop? in
            guard let icon = bookmark.icon, stopIcons.contains(icon), let point = coordinates(bookmark) else { return nil }
            return WatchContext.Stop(id: bookmark.id, name: bookmark.name, coordinates: point)
        }
        return (frequentPlaces, favourites, stops)
    }

    /// The user's own collections filled from `bookmarks` (each lists its `collectionIds`), then friends' shared ones
    /// with the places their own page gave in `sharedPlaces`. Private, archived, unnamed and empty ones are left out.
    public static func collections(owned: [WatchCollectionRow], shared: [WatchCollectionRow], bookmarks: [WatchBookmark],
                                   sharedPlaces: [String: [WatchBookmark]]) -> [WatchCollection] {
        func readable(_ row: WatchCollectionRow) -> String? {
            row.isPrivate || row.archivedAt != nil ? nil : row.name?.nilIfEmpty
        }
        let mine = owned.compactMap { row -> WatchCollection? in
            guard let name = readable(row) else { return nil }
            return WatchCollection(id: row.id, name: name, places: bookmarks.filter { $0.collectionIds?.contains(row.id) == true }.compactMap(place))
        }
        let theirs = shared.compactMap { row -> WatchCollection? in
            guard let name = readable(row) else { return nil }
            let handle = row.senderHandle.map { String($0.split(separator: "@").first ?? Substring($0)) }
            return WatchCollection(id: row.id, name: name, places: (sharedPlaces[row.id] ?? []).compactMap(place), sharedBy: handle,
                                   writable: row.role == "editor")
        }
        return (mine + theirs).filter { !$0.places.isEmpty }
    }

    private static func place(_ bookmark: WatchBookmark) -> WatchContext.Place? {
        guard let point = coordinates(bookmark) else { return nil }
        return WatchContext.Place(id: bookmark.id, kind: .saved, name: bookmark.name, subtitle: bookmark.address, coordinates: point,
                                  path: path(bookmark, point))
    }

    /// The server's rows always; the phone adds what only it can decrypt (friends, encrypted places, synced recents,
    /// saved trips) and its trip memory. Nil until either has answered.
    /// With 31m's keys the watch's own `friends`, `syncedRecents` and `privatePlaces` stand in for what the phone sends.
    public static func merge(server: WatchServerData?, phone: WatchContext?, recents: [WatchRecent], sessionServer: URL,
                             friends: [WatchContext.Friend]? = nil, syncedRecents: [WatchContext.Recent] = [],
                             privatePlaces: [WatchContext.Place] = [], now: Date = .now) -> WatchContext? {
        guard server != nil || phone != nil else { return nil }
        let phoneSettings = phone?.settings
        let settings = WatchContext.Settings(
            units: server?.units ?? phoneSettings?.units ?? .device(),
            language: server?.language ?? phoneSettings?.language ?? "en-US",
            mode: phoneSettings?.mode,
            haptics: server?.haptics ?? phoneSettings?.haptics ?? true,
            leaveBy: server?.leaveBy ?? phoneSettings?.leaveBy ?? false
        )
        let account = WatchContext.Account(handle: server?.handle ?? phone?.account.handle ?? "", displayName: phone?.account.displayName,
                                           server: sessionServer)
        return WatchContext(
            account: account,
            settings: settings,
            frequents: server.map(\.frequents) ?? phone?.frequents ?? [],
            favourites: union(union(server?.favourites ?? [], phone?.favourites ?? [], id: \.id), privatePlaces, id: \.id),
            savedStops: union(server?.savedStops ?? [], phone?.savedStops ?? [], id: \.id),
            recents: WatchRecents.merged(watch: recents, phone: syncedRecents.isEmpty ? phone?.recents ?? [] : syncedRecents),
            friends: friends ?? phone?.friends ?? [],
            tripMemory: phone?.tripMemory ?? TripMemory(),
            upcomingTrips: phone?.upcomingTrips ?? [],
            phoneLocation: phone?.phoneLocation,
            offlineAreas: phone?.offlineAreas ?? [],
            sentAt: max(server?.fetchedAt ?? .distantPast, phone?.sentAt ?? .distantPast)
        )
    }

    private static func union<T, ID: Hashable>(_ first: [T], _ second: [T], id: KeyPath<T, ID>) -> [T] {
        let seen = Set(first.map { $0[keyPath: id] })
        return first + second.filter { !seen.contains($0[keyPath: id]) }
    }

    private static func rank(_ type: String?) -> Int {
        type.flatMap(frequentOrder.firstIndex(of:)) ?? frequentOrder.count
    }

    private static func coordinates(_ bookmark: WatchBookmark) -> Coordinates? {
        guard let lat = bookmark.lat, let lng = bookmark.lng else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }

    /// The place's app path: its OSM id when it has one, else its point.
    private static func path(_ bookmark: WatchBookmark, _ point: Coordinates) -> String {
        if let osm = bookmark.externalIds?["osm"], osm.contains("/") { return "/place/\(osm)" }
        return "/place/coords/\(point.lat)/\(point.lng)"
    }
}

/// A search or place opened on the watch, with when.
public nonisolated struct WatchRecent: Codable, Equatable, Sendable {
    public var recent: WatchContext.Recent
    public var at: Date

    public init(_ recent: WatchContext.Recent, at: Date) {
        self.recent = recent
        self.at = at
    }
}

/// The watch's own recents (31j): kept on the watch, newest first, shown ahead of the phone's.
public nonisolated enum WatchRecents {
    public static let capacity = 20

    /// Puts `recent` first, dropping an earlier copy of it and anything past the capacity.
    public static func adding(_ recent: WatchContext.Recent, to list: [WatchRecent], at: Date) -> [WatchRecent] {
        let rest = list.filter { !same($0.recent, recent) }
        return Array(([WatchRecent(recent, at: at)] + rest).prefix(capacity))
    }

    /// The watch's newest first, then the phone's it doesn't already have.
    public static func merged(watch: [WatchRecent], phone: [WatchContext.Recent]) -> [WatchContext.Recent] {
        let own = watch.map(\.recent)
        return Array((own + phone.filter { recent in !own.contains { same($0, recent) } }).prefix(capacity))
    }

    /// Searches match by query; places by name and point, to about 10 m.
    static func same(_ a: WatchContext.Recent, _ b: WatchContext.Recent) -> Bool {
        guard a.kind == b.kind else { return false }
        switch a.kind {
        case .search:
            return (a.query ?? a.title).lowercased() == (b.query ?? b.title).lowercased()
        case .place:
            guard a.title == b.title else { return false }
            guard let p = a.coordinates, let q = b.coordinates else { return a.coordinates == nil && b.coordinates == nil }
            return p.meters(to: q) < 10
        }
    }
}
