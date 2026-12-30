import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

private func json(_ text: String) -> JSONValue { try! JSONValue(text: text) }

private func collection(_ fields: [String: JSONValue]) -> Parchment.Collection {
    var row: [String: JSONValue] = ["id": .string("c"), "userId": .string("u"), "scheme": .string("user-e2ee"),
                                    "createdAt": .string(""), "updatedAt": .string("")]
    row.merge(fields) { _, new in new }
    return Parchment.Collection(json: .object(row))!
}

private var nextId = 0
private func bookmark(_ icon: String = "cafe", _ fields: [String: JSONValue] = [:]) -> Bookmark {
    nextId += 1
    var row: [String: JSONValue] = ["id": .string("bm-\(nextId)"), "externalIds": .object(["osm": .string("node/\(nextId)")]),
                                    "name": .string("Place \(nextId)"), "lat": .number(0), "lng": .number(0), "icon": .string(icon),
                                    "iconPack": .string("maki"), "iconColor": .string("amber"), "userId": .string("u"),
                                    "createdAt": .string(""), "updatedAt": .string("")]
    row.merge(fields) { _, new in new }
    return Bookmark(json: .object(row))!
}

private func ids(_ ids: String...) -> JSONValue { .array(ids.map(JSONValue.string)) }

/// `library-sort.test.ts`.
struct LibrarySortTests {
    typealias Item = (name: String?, createdAt: String, updatedAt: String)
    let items: [Item] = [("Bravo", "2026-01-02", "2026-03-01"), ("alpha", "2026-01-03", "2026-02-01"), (nil, "2026-01-01", "2026-04-01")]

    @Test func sortsByNameWithMissingNamesFirst() {
        let sorted = LibrarySort.sorted(items, by: .init(by: .name, order: .ascending)) { $0 }
        #expect(sorted.map(\.name) == [nil, "alpha", "Bravo"])
    }

    @Test func sortsDatesNewestFirstWhenDescending() {
        let sorted = LibrarySort.sorted(items, by: .init(by: .updatedAt, order: .descending)) { $0 }
        #expect(sorted.map(\.updatedAt) == ["2026-04-01", "2026-03-01", "2026-02-01"])
    }

    @Test func flipsTheOrderWhenTheSameFieldIsPickedAgain() {
        #expect(LibrarySort.next(.init(by: .name, order: .ascending), picking: .name) == .init(by: .name, order: .descending))
    }

    @Test func startsNamesAToZAndEverythingElseNewestFirst() {
        #expect(LibrarySort.next(.init(by: .updatedAt, order: .descending), picking: .name) == .init(by: .name, order: .ascending))
        #expect(LibrarySort.next(.init(by: .name, order: .ascending), picking: .createdAt) == .init(by: .createdAt, order: .descending))
    }

    @Test func searchMatchesEveryWordFoldedAcrossFields() {
        #expect(LibrarySearch.matches("cafe ber", fields: ["Café", "Berlin"]))
        #expect(!LibrarySearch.matches("park", fields: ["Café", nil]))
        #expect(LibrarySearch.matches("  ", fields: []))
    }
}

/// `collection-display.test.ts`, `collection-order.test.ts`, `collection-persistence.test.ts`, `display-metadata.test.ts`
/// and `external-ids.test.ts`.
struct CollectionDisplayTests {
    @Test func aLockedCollectionShowsALockNeverAStaleIcon() {
        var locked = collection(["icon": .string("Coffee"), "iconColor": .string("rose")])
        locked.locked = true
        #expect(CollectionDisplay.icon(locked) == IconLook(icon: "Lock", iconPack: .lucide, color: "parchment"))
    }

    @Test func anOpenCollectionShowsItsOwnIcon() {
        let open = collection(["icon": .string("cafe"), "iconPack": .string("maki"), "iconColor": .string("rose")])
        #expect(CollectionDisplay.icon(open) == IconLook(icon: "cafe", iconPack: .maki, color: "rose"))
    }

    @Test func badgesWearEachCollectionThePlaceIsIn() {
        let coffee = collection(["id": .string("coffee"), "icon": .string("Coffee"), "iconColor": .string("amber")])
        let byId = ["coffee": coffee]
        #expect(CollectionDisplay.savedPlaceBadges(collectionIds: ["coffee", "gone"], frequentType: nil, collections: byId)
            == [IconLook(icon: "Coffee", iconPack: .lucide, color: "amber")])
        #expect(CollectionDisplay.savedPlaceBadges(collectionIds: [], frequentType: nil, collections: byId)
            == [IconLook(icon: "Bookmark", iconPack: .lucide, color: "cobalt")])
        #expect(CollectionDisplay.savedPlaceBadges(collectionIds: ["coffee"], frequentType: nil, collections: byId, except: "coffee").isEmpty)
        #expect(CollectionDisplay.savedPlaceBadges(collectionIds: [], frequentType: .home, collections: byId).isEmpty)
    }

    @Test func pickerOrderListsTheMostRecentlyUpdatedFirstAndPinsTheLastSaved() {
        let rows = [("old", "2026-01-01T00:00:00Z"), ("new", "2026-03-01T00:00:00Z"), ("mid", "2026-02-01T00:00:00Z")]
            .map { collection(["id": .string($0.0), "updatedAt": .string($0.1)]) }
        func order(_ last: String?) -> [String] {
            CollectionDisplay.pickerOrder(rows, lastSavedId: last).sorted { $0.value < $1.value }.map(\.key)
        }
        #expect(order(nil) == ["new", "mid", "old"])
        #expect(order("old") == ["old", "new", "mid"])
    }

    @Test func dropsAPrivateCollectionsDecryptedMetadataKeepingTheEnvelope() {
        let open = collection(["name": .string("Secret"), "description": .string("d"), "icon": .string("Lock"), "iconPack": .string("lucide"),
                               "iconColor": .string("ink"), "metadataEncrypted": .string("sealed")])
        let stored = CollectionDisplay.persistable(open)
        #expect(stored.name == nil && stored.description == nil && stored.icon == nil && stored.iconColor == nil)
        #expect(stored.metadataEncrypted == "sealed")
        let shareable = collection(["scheme": .string("server-key"), "name": .string("Food")])
        #expect(CollectionDisplay.persistable(shareable) == shareable)
    }

    @Test func stampsOnlyTheFieldsThatArePresent() {
        var row = collection(["name": .string("Old"), "icon": .string("Coffee")])
        CollectionDisplay.stamp(&row, with: CollectionMetadata(name: "New"))
        #expect(row.name == "New" && row.icon == "Coffee")
    }

    @Test func samePlaceMatchesOnAnySharedProviderId() {
        #expect(ExternalIds.isSamePlace(["osm": "node/1", "google": "g"], ["google": "g"]))
        #expect(!ExternalIds.isSamePlace(["osm": "node/1"], ["osm": "node/2"]))
        #expect(!ExternalIds.isSamePlace(["osm": "node/1"], ["google": "g"]))
    }
}

/// `place-type-filter.test.ts` and `frequents.ts`.
struct PlaceTypeFilterTests {
    let labels = ["cafe": "Cafe", "bar": "Bar", "park": "Park", "Home": "Home"]

    @Test func countsEachTypeMostCommonFirst() {
        let facets = PlaceTypeFilter.facets([bookmark("bar"), bookmark("cafe"), bookmark("bar"), bookmark("park")], labels: labels)
        #expect(facets.map { "\($0.label) \($0.count)" } == ["Bar 2", "Cafe 1", "Park 1"])
    }

    @Test func wearsTheLookOfTheRowsItStandsFor() {
        let facets = PlaceTypeFilter.facets([bookmark("cafe", ["iconColor": .string("forest")]), bookmark("cafe"), bookmark("bar")], labels: labels)
        #expect(facets.first?.look == IconLook(icon: "cafe", iconPack: .maki, color: "forest"))
    }

    @Test func offersNothingForOneTypeOrUnnamedTypes() {
        #expect(PlaceTypeFilter.facets([bookmark("cafe"), bookmark("cafe")], labels: labels).isEmpty)
        #expect(PlaceTypeFilter.facets([bookmark("cafe"), bookmark("triangle")], labels: labels).isEmpty)
    }

    @Test func typesAFrequentByTheLookItIsDrawnWith() {
        #expect(PlaceTypeFilter.key(bookmark("cafe", ["frequentType": .string("home")])) == "Home")
    }

    @Test func filtersByAnySelectedTypeInListOrder() {
        let all = [bookmark("cafe"), bookmark("bar"), bookmark("park")]
        #expect(PlaceTypeFilter.filter(all, selected: []) == all)
        #expect(PlaceTypeFilter.filter(all, selected: ["park", "cafe"]) == [all[0], all[2]])
    }

    @Test func frequentLooksAreFixedByType() {
        #expect(Frequents.chipMeta(bookmark("cafe", ["frequentType": .string("work")])).look == IconLook(icon: "Briefcase", iconPack: .lucide, color: "iris"))
        let custom = Frequents.chipMeta(bookmark("cafe", ["frequentType": .string("custom"), "name": .string("Gym")]))
        #expect(custom.look == IconLook(icon: "Star", iconPack: .lucide, color: "amber") && custom.title == "Gym")
        #expect(Frequents.chipMeta(bookmark("cafe")).look == IconLook(icon: "cafe", iconPack: .maki, color: "amber"))
    }

    @Test func derivesExternalIdsFromTheFirstSlash() {
        #expect(Frequents.deriveExternalIds("osm/node/123") == ["osm": "node/123"])
        #expect(Frequents.deriveExternalIds("pelias/a/b") == ["pelias": "a/b"])
        #expect(Frequents.deriveExternalIds("nope").isEmpty)
        #expect(Frequents.deriveExternalIds("/x").isEmpty)
    }
}

/// `saved-places-layers.test.ts` and `saved-places-features.test.ts`.
struct SavedPlacesTests {
    let labels = SavedPlaces.Labels(frequents: "Frequents", uncategorized: "Unfiled", locked: "Locked", untitled: "Untitled")
    let food = collection(["id": .string("food"), "scheme": .string("server-key"), "name": .string("Food"), "icon": .string("Coffee"),
                           "iconColor": .string("amber")])
    let parks = collection(["id": .string("parks"), "scheme": .string("server-key"), "name": .string("Parks"), "icon": .string("Trees"),
                            "iconColor": .string("forest")])

    private func project(_ collections: [Parchment.Collection], _ bookmarks: [Bookmark], layers: [String: Bool] = [:],
                         groups: [String: Bool] = [:]) -> SavedPlaces.Projection? {
        SavedPlaces.projection(collections: collections, bookmarks: bookmarks, layerOverrides: layers, groupOverrides: groups, labels: labels)
    }

    @Test func projectsOneRowPerNonEmptyCollectionPlusUnfiled() {
        let projection = project([food, parks], [bookmark("cafe", ["collectionIds": ids("food")]), bookmark("x")])
        #expect(projection?.rows.map(\.id) == ["virtual:collection:food", "virtual:collection:uncategorized"])
    }

    @Test func leavesArchivedCollectionsOffAndDropsTheGroupWhenNothingIsSaved() {
        var archived = food
        archived.row["archivedAt"] = .string("2026-01-01T00:00:00Z")
        #expect(project([archived], [bookmark("cafe", ["collectionIds": ids("food")])])?.rows.map(\.id) == [])
        #expect(project([food], []) == nil)
    }

    @Test func defaultsOnAndHidesOnlyWhatTheUserSwitchedOff() {
        let places = [bookmark("cafe", ["collectionIds": ids("food")]), bookmark("park", ["collectionIds": ids("parks")])]
        #expect(project([food, parks], places)?.visibility.collectionIds == ["food", "parks"])
        #expect(project([food, parks], places, layers: ["virtual:collection:food": false])?.visibility.collectionIds == ["parks"])
    }

    @Test func masksEveryChildWhenTheGroupIsOffButKeepsTheirOwnState() {
        let projection = project([food], [bookmark("cafe", ["collectionIds": ids("food")]), bookmark("x")], groups: [SavedPlaces.groupId: false])
        #expect(projection?.visibility == SavedPlaces.Visibility(enabled: false))
        #expect(projection?.rows.allSatisfy(\.visible) == true)
    }

    @Test func labelsLockedAndUntitledCollections() {
        var locked = collection(["id": .string("secret")])
        locked.locked = true
        let untitled = collection(["id": .string("blank"), "scheme": .string("server-key")])
        let projection = project([locked, untitled], [bookmark("a", ["collectionIds": ids("blank")])])
        #expect(projection?.rows.map(\.name).sorted() == ["Locked", "Untitled"])
    }

    @Test func bucketsFrequentsSeparatelyAndDoesNotCountThemTowardTheirCollection() {
        let projection = project([food], [bookmark("a", ["frequentType": .string("home"), "collectionIds": ids("food")]),
                                          bookmark("b", ["collectionIds": ids("food")])])
        #expect(projection?.rows.map(\.id) == ["virtual:collection:frequents", "virtual:collection:food"])
        #expect(projection?.rows.last?.count == 1)
    }

    @Test func keepsAnEncryptedCollectionWithNoBookmarkRows() {
        let secret = collection(["id": .string("secret"), "name": .string("Secret")])
        #expect(project([secret], [])?.rows.map(\.id) == ["virtual:collection:secret"])
    }

    @Test func drawsAPlaceWhileAnyOfItsCollectionsIsOnInTheFirstVisibleLook() {
        let both = bookmark("cafe", ["collectionIds": ids("food", "parks")])
        let byId = ["food": food, "parks": parks]
        var visibility = SavedPlaces.Visibility(enabled: true, collectionIds: ["food", "parks"])
        #expect(SavedPlaces.places(bookmarks: [both], points: [:], visibility: visibility, collections: byId).first?.look.icon == "Coffee")
        visibility.collectionIds = ["parks"]
        #expect(SavedPlaces.places(bookmarks: [both], points: [:], visibility: visibility, collections: byId).first?.look.icon == "Trees")
        visibility.collectionIds = []
        #expect(SavedPlaces.places(bookmarks: [both], points: [:], visibility: visibility, collections: byId).isEmpty)
    }

    @Test func governsUnfiledAndFrequentsByTheirOwnToggles() {
        let unfiled = bookmark("x")
        let home = bookmark("y", ["frequentType": .string("home")])
        let on = SavedPlaces.Visibility(enabled: true, frequents: true, uncategorized: false)
        let places = SavedPlaces.places(bookmarks: [unfiled, home], points: [:], visibility: on, collections: [:])
        #expect(places.map(\.id) == [home.id])
        #expect(places.first?.look == IconLook(icon: "Home", iconPack: .lucide, color: "cobalt"))
    }

    @Test func skipsPlacesWithoutCoordinatesAndFallsBackToABookmarkGlyph() {
        let nowhere = bookmark("x", ["lat": .null, "collectionIds": ids("ghost")])
        let somewhere = bookmark("y", ["collectionIds": ids("ghost")])
        let visibility = SavedPlaces.Visibility(enabled: true, collectionIds: ["ghost"])
        let places = SavedPlaces.places(bookmarks: [nowhere, somewhere], points: [:], visibility: visibility, collections: [:])
        #expect(places.map(\.id) == [somewhere.id])
        #expect(places.first?.look == IconLook(icon: "Bookmark", iconPack: .lucide, color: "cobalt"))
    }

    @Test func mergesDecryptedPointsFromVisibleCollectionsOnly() {
        let point = DecryptedPoint(id: "p", collectionId: "secret", point: CollectionPoint(json: json(#"{"name":"P","lat":1,"lng":2}"#)),
                                   createdAt: "", updatedAt: "")
        let hidden = DecryptedPoint(id: "q", collectionId: "other", point: point.point, createdAt: "", updatedAt: "")
        let visibility = SavedPlaces.Visibility(enabled: true, collectionIds: ["secret"])
        let places = SavedPlaces.places(bookmarks: [], points: ["secret": [point], "other": [hidden]], visibility: visibility, collections: [:])
        #expect(places.map(\.id) == ["p"])
    }
}
