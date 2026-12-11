import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func bookmark(_ fields: [String: JSONValue] = [:]) -> Bookmark {
    var row: [String: JSONValue] = ["id": .string("b"), "externalIds": .object(["osm": .string("node/1")]), "name": .string("Cafe"),
                                    "lat": .number(1), "lng": .number(2), "icon": .string("cafe"), "iconPack": .string("maki"),
                                    "iconColor": .string("amber"), "createdAt": .string(""), "updatedAt": .string("")]
    row.merge(fields) { _, new in new }
    return Bookmark(json: .object(row))!
}

/// `bookmark-history.test.ts`, with the web's `t` stand-in that prints the key and its arguments.
struct BookmarkHistoryTests {
    private func state(_ ids: [String], _ fields: [String: JSONValue] = [:]) -> SavedState {
        SavedState(bookmark: bookmark(fields), collectionIds: ids)
    }

    private func say(_ from: SavedState?, _ to: SavedState?, _ undoing: Bool = false) -> String {
        BookmarkHistory.describe(from: from, to: to, undoing: undoing, unnamed: "bookmark",
                                 collectionNames: { $0.map { $0.uppercased() }.joined(separator: ", ") }) { key, args in
            "\(key) \(args.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: " "))"
        }
    }

    @Test func keepsABookmarkThatIsFiledOrIsAFrequent() {
        #expect(!state([]).isKept)
        #expect(state(["c"]).isKept)
        #expect(state([], ["frequentType": .string("home")]).isKept)
    }

    @Test func saysRemovedWhenNothingKeepsIt() {
        #expect(say(state(["c"]), state([])) == "history.removed name=Cafe")
        #expect(say(state(["c"]), nil) == "history.removed name=Cafe")
    }

    @Test func saysSavedNamingTheCollectionWhenThereIsOne() {
        #expect(say(nil, state(["a", "b"])) == "history.savedTo collection=A, B name=Cafe")
        #expect(say(nil, state([], ["frequentType": .string("home")])) == "history.saved name=Cafe")
    }

    @Test func saysPutBackWhenUndoingARemoval() {
        #expect(say(nil, state(["a"]), true) == "history.putBackIn collection=A name=Cafe")
        #expect(say(nil, state([], ["frequentType": .string("home")]), true) == "history.putBack name=Cafe")
    }

    @Test func namesWhatItWasAddedToOrRemovedFrom() {
        #expect(say(state(["a"]), state(["a", "b"])) == "history.addedTo collection=B name=Cafe")
        #expect(say(state(["a"]), state(["a", "b"]), true) == "history.putBackIn collection=B name=Cafe")
        #expect(say(state(["a", "b"]), state(["a"])) == "history.removedFrom collection=B name=Cafe")
    }

    @Test func saysUpdatedWhenTheFilingDidNotChange() {
        #expect(say(state(["a"]), state(["a"])) == "history.updated name=Cafe")
        #expect(say(state(["a"]), state(["a"]), true) == "history.changedBack name=Cafe")
    }

    @Test func fallsBackToTheEntityNameForANamelessBookmark() {
        #expect(say(state(["a"], ["name": .string("")]), nil) == "history.removed name=bookmark")
    }
}

/// `bookmark-fields.test.ts` and `closestThemeColor`.
struct BookmarkFieldsTests {
    private func place(_ configure: (inout Place) -> Void = { _ in }) -> Place {
        var place = Place(id: "osm/node/1")
        place.externalIds = ["osm": "node/1"]
        place.name = AttributedValue(value: "Cafe", sourceId: "osm", timestamp: nil)
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: Coordinates(lat: 1, lng: 2)), sourceId: "osm", timestamp: nil)
        place.icon = PlaceIcon(category: "food_and_drink", icon: "cafe", iconPack: "maki")
        configure(&place)
        return place
    }

    @Test func recordsThePlaceItsIconAndWhereItIs() throws {
        let fields = try BookmarkFields.of(place(), categoryColor: "#F59E0B").get()
        #expect(fields["externalIds"] == .object(["osm": .string("node/1")]))
        #expect(fields["name"] == .string("Cafe") && fields["lat"] == .number(1) && fields["lng"] == .number(2))
        #expect(fields["icon"] == .string("cafe") && fields["iconPack"] == .string("maki"))
        #expect(fields["iconColor"] == .string("compass") || fields["iconColor"] == .string("coral") || fields["iconColor"] == .string("amber"))
    }

    @Test func prefersTheNameItWasGivenAndToleratesABarePlace() throws {
        #expect(try BookmarkFields.of(place(), name: "Mine", categoryColor: nil).get()["name"] == .string("Mine"))
        let bare = try BookmarkFields.of(place { $0.name = nil; $0.icon = nil }, categoryColor: nil).get()
        #expect(bare["name"] == .string("") && bare["icon"] == nil && bare["iconColor"] == .string("cobalt"))
    }

    @Test func refusesAPlaceWithoutIdsOrCoordinates() {
        #expect(throws: BookmarkFields.ProblemError(problem: .noExternalIds)) { try BookmarkFields.of(place { $0.externalIds = [:] }, categoryColor: nil).get() }
        #expect(throws: BookmarkFields.ProblemError(problem: .noCoordinates)) { try BookmarkFields.of(place { $0.geometry = nil }, categoryColor: nil).get() }
    }

    @Test func snapsColoursToTheNearestThemeColour() {
        #expect(ThemeColorMatch.closest(nil) == .cobalt)
        #expect(ThemeColorMatch.closest("not a colour") == .cobalt)
        #expect(ThemeColorMatch.closest("hsl(240, 80%, 50%)") == .cobalt)
        #expect(ThemeColorMatch.closest("hsl(135, 60%, 40%)") == .forest)
        #expect(ThemeColorMatch.closest("hsl(355, 70%, 50%)") == .magenta)
        #expect(ThemeColorMatch.closest("hsl(0, 5%, 50%)") == .parchment)
        #expect(ThemeColorMatch.closest("hsl(0, 15%, 50%)") == .ink)
    }
}

/// The membership union in `usePlaceCollections`: shareable from the bookmark, private from decrypted points.
@MainActor
struct PlaceMembershipTests {
    @Test func unitesTheBookmarksCollectionsWithPrivatePoints() async {
        let bookmarks = BookmarksStore()
        let points = PrivatePointsStore()
        bookmarks.apply(upsert: bookmark(["collectionIds": .array([.string("food")])]))
        let actions = SavedPlaceActions(bookmarks: bookmarks, points: points)
        var place = Place(id: "osm/node/1")
        place.externalIds = ["osm": "node/1", "google": "g"]
        let target = SavedPlaceActions.Target(place: place)
        #expect(actions.collectionIds(for: target) == ["food"])
        #expect(actions.isSaved(target))

        var other = Place(id: "osm/node/9")
        other.externalIds = ["osm": "node/9"]
        #expect(!actions.isSaved(SavedPlaceActions.Target(place: other)))
    }
}
