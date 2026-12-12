import Foundation
import Testing
@testable import ParchmentKit

private let here = Coordinates(lat: 35.2271, lng: -80.8431)
private let newYork = TimeZone(identifier: "America/New_York")!
private let us = Locale(identifier: "en_US")

/// A Wednesday, 10:30 in New York.
private let wednesday = ISO8601DateFormatter().date(from: "2027-01-06T15:30:00Z")!

@Suite struct WatchPlacePageTests {
    @Test func looksUpByIdThenNameThenPoint() {
        let osm = WatchPlaceRef(id: "b1", name: "Amélie's", coordinates: here, path: "/place/osm/node/42")
        #expect(WatchPlacePage.query(osm) == ["source": "osm", "id": "node/42", "fields": "watch"])
        let searched = WatchPlaceRef(id: "nominatim-7", name: "Amélie's", coordinates: here)
        #expect(WatchPlacePage.query(searched)["name"] == "Amélie's")
        let home = WatchPlaceRef(id: "h", name: "Home", coordinates: here, path: "/place/coords/35.2/-80.8", frequent: "home")
        #expect(WatchPlacePage.query(home) == ["lat": "35.2271", "lng": "-80.8431", "fields": "watch"])
    }

    @Test func readsTheWatchFieldsAsThePageShowsThem() throws {
        let json = #"""
        {"id":"osm/node/42","externalIds":{"osm":"node/42"},
         "name":{"value":"Amélie's","sourceId":"osm"},"placeType":{"value":"cafe","sourceId":"osm"},
         "geometry":{"value":{"type":"point","center":{"lat":35.25,"lng":-80.8}},"sourceId":"osm"},
         "address":{"value":{"street1":"2424 N Davidson St","locality":"Charlotte"},"sourceId":"osm"},
         "contactInfo":{"phone":{"value":"+1 704 376 1781","sourceId":"osm"}},
         "openingHours":{"value":{"regularHours":[{"day":3,"open":"07:00","close":"21:00"},{"day":4,"open":"07:00","close":"21:00"}],
           "isOpen24_7":false,"isPermanentlyClosed":false,"isTemporarilyClosed":false},"sourceId":"osm"},
         "ratings":{"rating":{"value":0.9,"sourceId":"g"},"reviewCount":{"value":120,"sourceId":"g"}},
         "timezone":"America/New_York"}
        """#
        let details = try JSONDecoder().decode(WatchPlaceDetails.self, from: Data(json.utf8))
        let ref = WatchPlaceRef(id: "x", name: "Row name", coordinates: here)
        let page = WatchPlacePage.make(ref, details: details, now: wednesday, deviceZone: newYork, locale: us)
        #expect(page.name == "Amélie's")
        #expect(page.kind?.hasPrefix("Cafe · 4.5 ★") == true)
        #expect(page.open == true)
        #expect(page.status?.contains("9") == true)
        #expect(page.week.count == 7)
        #expect(page.week[0].today)
        #expect(page.today == page.week[0].hours)
        #expect(page.week[2].hours == String(localized: "place.hours.closed", locale: us))
        #expect(page.address == "2424 N Davidson St, Charlotte")
        #expect(page.phone == "+1 704 376 1781")
    }

    @Test func withoutDetailsItKeepsTheRowsName() {
        let page = WatchPlacePage.make(WatchPlaceRef(id: "x", name: "Row name", coordinates: here), details: nil)
        #expect(page == WatchPlacePage(name: "Row name"))
    }
}

@Suite struct WatchPlaceSaveTests {
    private let details = WatchPlaceDetails(id: "osm/node/42", externalIds: ["osm": "node/42"], name: "Amélie's", center: here,
                                            address: Address(formatted: "2424 N Davidson St"))

    @Test func aNewPlaceIsCreatedInTheCollection() throws {
        let ref = WatchPlaceRef(id: "x", name: "Amélie's", coordinates: here)
        let fields = try #require(WatchPlaceSave.fields(ref, details: details))
        let body = WatchPlaceSave.change(fields, existing: nil, target: .collection(id: "c1", name: "Coffee"))
        #expect(body["collectionIds"] == .array(["c1"]))
        #expect(body["externalIds"] == .object(["osm": "node/42"]))
        #expect(body["iconColor"] == "cobalt")
        #expect(body["frequentType"] == nil)
    }

    @Test func aSavedPlaceIsTaggedOrFiledWhereItIs() throws {
        let fields = try #require(WatchPlaceSave.fields(WatchPlaceRef(id: "x", name: "A", coordinates: here), details: details))
        let bookmark = WatchBookmark(id: "b1", name: "A", lat: here.lat, lng: here.lng, externalIds: ["osm": "node/42"], collectionIds: ["c0"])
        let existing = try #require(WatchPlaceSave.existing(fields, in: [bookmark]))
        #expect(WatchPlaceSave.change(fields, existing: existing, target: .frequent("work")) == ["frequentType": "work"])
        #expect(WatchPlaceSave.change(fields, existing: existing, target: .collection(id: "c1", name: "C"))
            == ["collectionIds": .array(["c0", "c1"])])
    }

    @Test func aFrequentOrABarePointHasNothingToSaveBy() {
        #expect(WatchPlaceSave.fields(WatchPlaceRef(id: "h", name: "Home", coordinates: here, frequent: "home"), details: nil) == nil)
        #expect(WatchPlaceSave.fields(WatchPlaceRef(id: "p", name: "Pin", coordinates: here, path: "/place/coords/1/2"), details: nil) == nil)
        #expect(WatchPlaceSave.fields(WatchPlaceRef(id: "p", name: "Pin", coordinates: here, path: "/place/osm/node/9"), details: nil)?["externalIds"]
            == .object(["osm": "node/9"]))
    }
}

@Suite struct WatchCollectionsTests {
    private func bookmark(_ id: String, _ collections: [String]) -> WatchBookmark {
        WatchBookmark(id: id, name: id, lat: here.lat, lng: here.lng, collectionIds: collections)
    }

    @Test func ownThenSharedLeavingOutPrivateArchivedAndEmpty() {
        let owned = [
            WatchCollectionRow(id: "coffee", name: "Coffee"),
            WatchCollectionRow(id: "secret", name: "Secret", scheme: "user-e2ee"),
            WatchCollectionRow(id: "old", name: "Old", archivedAt: "2026-01-01"),
            WatchCollectionRow(id: "empty", name: "Empty"),
        ]
        let shared = [WatchCollectionRow(id: "lunch", name: "Lunch", role: "viewer", senderHandle: "maya@parchment.app")]
        let lists = WatchStandalone.collections(owned: owned, shared: shared, bookmarks: [bookmark("a", ["coffee", "secret"]), bookmark("b", ["old"])],
                                                sharedPlaces: ["lunch": [bookmark("m", [])]])
        #expect(lists.map(\.id) == ["coffee", "lunch"])
        #expect(lists[0].places.map(\.id) == ["a"])
        #expect(lists[0].writable)
        #expect(lists[1].sharedBy == "maya")
        #expect(!lists[1].writable)
    }
}

@Suite struct WatchRouteChoicesTests {
    private func trip(_ end: String, modes: [String]) -> String {
        let segments = modes.map { #"{"mode":"\#($0)","instructions":[]}"# }.joined(separator: ",")
        return #"{"trip":{"earliestStartTime":"2027-01-01T09:00:00Z","latestEndTime":"2027-01-01T\#(end):00Z","segments":[\#(segments)]}}"#
    }

    @Test func upToThreeInTheModeFirstToArriveFirst() throws {
        let json = #"{"trips":[\#(trip("09:30", modes: ["driving"])),\#(trip("09:50", modes: ["walking"])),\#(trip("09:20", modes: ["driving"])),\#(trip("09:40", modes: ["walking", "driving"])),\#(trip("09:45", modes: ["driving"]))]}"#
        let response = try JSONDecoder().decode(LeavePlan.Response.self, from: Data(json.utf8))
        let raw = try JSONDecoder().decode(JSONValue.self, from: Data(json.utf8))
        let options = (raw["trips"]?.arrayValue ?? []).enumerated().map { index, trip in trip.objectValue.map { TripResponse.mapCandidate($0, index: index) } }
        #expect(WatchRouteService.choices(response, options: options, mode: "driving") == [2, 0, 3])
        #expect(WatchRouteService.choices(response, options: options, mode: "biking") == [2, 0, 3])
    }
}
