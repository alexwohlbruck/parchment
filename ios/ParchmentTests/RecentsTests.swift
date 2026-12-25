import Foundation
import GRDB
@testable import Parchment
@testable import ParchmentKit
import Testing

private func search(_ query: String, kind: String? = nil, at: Double = 1, _ extra: [String: JSONValue] = [:]) -> RecentSearchEntry {
    var row: [String: JSONValue] = ["query": .string(query), "at": .number(at)]
    if let kind { row["kind"] = .string(kind) }
    row.merge(extra) { _, new in new }
    return RecentSearchEntry(row)
}

private func recent(_ id: String, at: Double = 1, lat: Double? = 40.7, lng: Double? = -73.9) -> RecentPlaceEntry {
    var row: [String: JSONValue] = ["id": .string(id), "title": .string(id), "at": .number(at)]
    if let lat { row["lat"] = .number(lat) }
    if let lng { row["lng"] = .number(lng) }
    return RecentPlaceEntry(row)
}

/// `recent-entries.test.ts`.
struct RecentEntriesTests {
    @Test func identitiesFoldCaseAndSpaceAndKeepKindsApart() {
        #expect(search(" Cafe ").identity == search("cafe").identity)
        #expect(search("Cafés", kind: "category", ["categoryId": .string("amenity/cafe")]).identity == "category:amenity/cafe")
        #expect(search("Cafés", kind: "text").identity == "text:cafés")
        #expect(search("Starbucks", kind: "brand", ["brandKey": .string("Q37158")]).identity == "brand:Q37158")
        #expect(search("Why?", kind: "ask").identity == "ask:why?")
        #expect(recent("osm/node/1").identity == "place:osm/node/1")
    }

    @Test func titlesAPlaceByNameThenAddressThenPointThenUntitled() {
        var place = Place(id: "osm/node/1")
        place.name = AttributedValue(value: "Café", sourceId: "osm", timestamp: nil)
        #expect(RecentEntries.placeEntry(place, untitled: "Location")?.title == "Café")
        place.name = nil
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: Coordinates(lat: 40.712_34, lng: -73.987_65)), sourceId: "osm", timestamp: nil)
        #expect(RecentEntries.placeEntry(place, untitled: "Location")?.title == "40.7123, -73.9877")
        #expect(RecentEntries.placeEntry(Place(id: "osm/node/2"), untitled: "Location")?.title == "Location")
        #expect(RecentEntries.placeEntry(Place(id: ""), untitled: "Location") == nil)
    }

    @Test func keepsTheAddressAsTheSubtitleOfANamedPlace() {
        var place = Place(id: "osm/node/1")
        place.name = AttributedValue(value: "Café", sourceId: "osm", timestamp: nil)
        place.address = AttributedValue(value: Address(street1: "1 Main St", locality: "Brooklyn"), sourceId: "osm", timestamp: nil)
        place.icon = PlaceIcon(category: "food_and_drink", icon: "cafe", iconPack: "maki")
        let entry = RecentEntries.placeEntry(place, untitled: "Location")
        #expect(entry?.subtitle == "1 Main St, Brooklyn")
        #expect(entry?.icon == "cafe" && entry?.category == "food_and_drink")
    }

    @Test func subtitleJoinsTheSubtitleAndTheTime() {
        #expect(RecentEntries.subtitle("Brooklyn", at: 1000) { _ in "3 hours ago" } == "Brooklyn · 3 hours ago")
        #expect(RecentEntries.subtitle(nil, at: 1000) { _ in "now" } == "now")
    }
}

/// `recent-place-markers.test.ts`.
struct RecentPlaceMarkersTests {
    @Test func keepsTheNewestEntriesUpToTheLimit() {
        let entries = [recent("osm/node/3"), recent("osm/node/2"), recent("osm/node/1")]
        #expect(RecentEntries.markers(entries, saved: [], selectedId: nil, limit: 2).map(\.id) == ["osm/node/3", "osm/node/2"])
    }

    @Test func skipsTransitLinesAndEntriesWithoutCoordinates() {
        let entries = [recent("transit-route/f:1"), recent("osm/node/2"), recent("osm/node/3", lat: nil)]
        #expect(RecentEntries.markers(entries, saved: [], selectedId: nil).map(\.id) == ["osm/node/2"])
    }

    @Test func leavesSavedAndSelectedPlacesToTheirOwnMarkersAndFillsFromOlderOnes() {
        let entries = [recent("osm/node/1"), recent("osm/node/2"), recent("osm/node/3"), recent("osm/node/4")]
        let result = RecentEntries.markers(entries, saved: [["osm": "node/1"]], selectedId: "osm/node/3", limit: 2)
        #expect(result.map(\.id) == ["osm/node/2", "osm/node/4"])
    }

    @Test func fallsBackToAHistoryGlyph() {
        #expect(RecentEntries.icon(recent("coords/1/2")) == ("History", .lucide))
    }
}

/// The blob list's merge, dedupe and cap (`recents-blob.service.test.ts`).
struct RecentsListTests {
    private func list(_ cap: Int = 100) -> RecentsList<RecentSearchEntry> { RecentsList(identity: { $0.identity }, cap: cap) }

    @Test func recordAppendsMovesRepeatsToTheFrontAndListsNewestFirst() {
        let recorded = list().recording(search("a", at: 1)).recording(search("b", at: 2)).recording(search("A", at: 3))
        #expect(recorded.newestFirst.map(\.query) == ["A", "b"])
    }

    @Test func evictsTheOldestOverTheCap() {
        let recorded = (1...5).reduce(list(3)) { $0.recording(search("q\($1)", at: Double($1))) }
        #expect(recorded.entries.map(\.query) == ["q3", "q4", "q5"])
    }

    @Test func mergesEntriesRecordedBeforeTheLoadAfterTheServers() {
        let local = list().recording(search("local", at: 9))
        let merged = local.merged(server: [search("one", at: 1), search("two", at: 2)])
        #expect(merged.entries.map(\.query) == ["one", "two", "local"])
    }

    @Test func aLocalWriteWinsOverAServerDuplicate() {
        let local = list().recording(search("Cafe", at: 9, ["iconName": .string("local")]))
        let merged = local.merged(server: [search("cafe", at: 1), search("tea", at: 2)])
        #expect(merged.entries.map(\.query) == ["tea", "Cafe"])
        #expect(merged.entries.last?.iconName == "local")
    }

    @Test func keepsTextAndCategoryEntriesDistinct() {
        let merged = list().recording(search("Cafés", kind: "text")).recording(search("Cafés", kind: "category", ["categoryId": .string("c")]))
        #expect(merged.entries.count == 2)
    }

    @Test func retainDropsWhatItShould() {
        let recorded = list().recording(search("a")).recording(search("b"))
        #expect(recorded.retaining { $0.query != "a" }.entries.map(\.query) == ["b"])
    }

    @Test func matchingRecentsContainTheQueryButAreNotIt() {
        let searches = [search("cafe", at: 1), search("cafe au lait", at: 3)]
        let places = [recent("osm/node/1", at: 2)]
        let items = RecentItem.matching("Cafe", searches: searches, places: places)
        #expect(items.map(\.label) == ["cafe au lait"])
        #expect(RecentItem.merged(searches: searches, places: places).map(\.at) == [3, 2, 1])
    }
}

/// The sealed copy: recents survive a relaunch offline, and never reach the database as plain text.
@MainActor
struct RecentsMirrorTests {
    @Test func paintsFromTheSealedCopyAndStoresNoPlaintext() async throws {
        let scope = AccountScope(paths: temporaryPaths(), secure: MemorySecureStore())
        let store = RecentsStore(identity: IdentityStore(), scope: scope, debounce: .seconds(3600))
        scope.register(store)
        let account = try #require(await scope.open(server: URL(string: "http://localhost:5000")!, userId: "u1"))
        store.record(place: recent("osm/node/7", at: 5).with(title: "Fixture Bakery"))
        await settle()
        scope.close()
        #expect(store.places.entries.isEmpty)

        _ = await scope.open(server: account.server, userId: "u1")
        await settle()
        #expect(store.places.entries.map(\.title) == ["Fixture Bakery"])
        let raw = try await account.database.pool.read { db in try Data.fetchAll(db, sql: "SELECT envelope FROM sealed") }
        #expect(!raw.isEmpty)
        #expect(raw.allSatisfy { String(decoding: $0, as: UTF8.self).contains("Fixture Bakery") == false })
    }

    @Test func clearAllEmptiesBothListsAndTheSealedCopy() async throws {
        let scope = AccountScope(paths: temporaryPaths(), secure: MemorySecureStore())
        let store = RecentsStore(identity: IdentityStore(), scope: scope, debounce: .seconds(3600))
        scope.register(store)
        let account = try #require(await scope.open(server: URL(string: "http://localhost:5000")!, userId: "u1"))
        store.record(place: recent("osm/node/7", at: 5))
        store.record(search: search("coffee"))
        await settle()
        store.clearAll()
        #expect(store.places.entries.isEmpty && store.searches.entries.isEmpty)
        await settle()
        scope.close()

        _ = await scope.open(server: account.server, userId: "u1")
        await settle()
        #expect(store.places.entries.isEmpty && store.searches.entries.isEmpty)
    }
}

private extension RecentPlaceEntry {
    func with(title: String) -> RecentPlaceEntry {
        var copy = self
        copy.row["title"] = .string(title)
        return copy
    }
}
