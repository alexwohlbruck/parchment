import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func bookmark(_ id: String, _ fields: [String: JSONValue] = [:]) -> Bookmark {
    var row: [String: JSONValue] = ["id": .string(id), "externalIds": .object(["osm": .string("node/\(id)")]), "name": .string("Place \(id)"),
                                    "lat": .number(35.2), "lng": .number(-80.8), "icon": .string("cafe"), "iconPack": .string("maki"),
                                    "iconColor": .string("amber"), "createdAt": .string(""), "updatedAt": .string("")]
    row.merge(fields) { _, new in new }
    return Bookmark(json: .object(row))!
}

private func collection(_ id: String, _ fields: [String: JSONValue] = [:]) -> Parchment.Collection {
    var row: [String: JSONValue] = ["id": .string(id), "name": .string("List \(id)"), "icon": .string("Star"), "iconColor": .string("cobalt")]
    row.merge(fields) { _, new in new }
    return Parchment.Collection(json: .object(row))!
}

struct AppLinksTests {
    @Test func directionsLinkRoundTripsItsDestination() {
        let destination = AppLinks.Destination(coordinates: Coordinates(lat: 35.2271, lng: -80.8431), name: "Home, sweet home", mode: "transit")
        let url = AppLinks.directions(to: destination)
        #expect(url.absoluteString.hasPrefix("parchment:///directions?to=35.227100,-80.843100,Home"))
        #expect(AppLinks.destination(url) == destination)
    }

    @Test func directionsLinkWithoutANameOrMode() {
        let url = AppLinks.directions(to: .init(coordinates: Coordinates(lat: 1, lng: 2)))
        #expect(AppLinks.destination(url) == .init(coordinates: Coordinates(lat: 1, lng: 2)))
    }

    @Test func otherLinksAreNotDirectionsTo() {
        #expect(AppLinks.destination(URL(string: "parchment:///directions?wp=1,2")!) == nil)
        #expect(AppLinks.destination(URL(string: "parchment:///directions?to=91,2")!) == nil)
        #expect(AppLinks.destination(URL(string: "https://map.parchment.app/directions?to=1,2")!) == nil)
    }

    @Test func webPathKeepsTheQueryAndEncoding() {
        #expect(AppLinks.webPath(AppLinks.path("/place/location/Caf%C3%A9/1/2?tab=visits")) == "/place/location/Caf%C3%A9/1/2?tab=visits")
        #expect(AppLinks.webPath(URL(string: "parchment://")!) == "/")
        #expect(AppLinks.webPath(AppLinks.navigate) == "/navigate")
    }
}

@MainActor
struct PlatformSnapshotBuilderTests {
    private let labels = PlatformSnapshotBuilder.Labels(frequent: { "\($0.rawValue)-label" }, collection: { $0.name ?? "" })

    private func make(_ bookmarks: [Bookmark], _ collections: [Parchment.Collection] = []) -> PlatformSnapshot {
        PlatformSnapshotBuilder.make(server: URL(string: "https://api.parchment.app")!, userId: "u", units: .metric, mode: "walking",
                                     bookmarks: bookmarks, collections: collections, labels: labels)
    }

    @Test func frequentsComeFirstInCanonicalOrderWithTheirLabels() {
        let snapshot = make([
            bookmark("1", ["frequentType": .string("custom"), "name": .string("Gym")]),
            bookmark("2", ["frequentType": .string("work")]),
            bookmark("3", ["frequentType": .string("home")]),
        ])
        #expect(snapshot.frequents.map(\.name) == ["home-label", "work-label", "Gym"])
        #expect(snapshot.home?.id == "3")
        #expect(snapshot.frequents[0].path == "/place/node/3")
        #expect(snapshot.places.isEmpty)
    }

    @Test func savedStationsAreStopsAndPlaces() {
        let snapshot = make([bookmark("1", ["icon": .string("rail-metro")]), bookmark("2")])
        #expect(snapshot.stops.map(\.id) == ["1"])
        #expect(snapshot.places.map(\.id) == ["1", "2"])
    }

    @Test func placesNameTheirCollectionsButNotLockedOnes() {
        var locked = collection("b")
        locked.locked = true
        let snapshot = make([bookmark("1", ["collectionIds": .array([.string("a"), .string("b")])])], [collection("a"), locked])
        #expect(snapshot.places[0].collections == ["List a"])
    }

    @Test func onlyCollectionsTheUserCanSaveToAreOffered() {
        let snapshot = make([], [
            collection("mine"),
            collection("viewer", ["role": .string("viewer")]),
            collection("archived", ["archivedAt": .string("2026-01-01")]),
            collection("editor", ["role": .string("editor")]),
        ])
        #expect(snapshot.collections.map(\.id) == ["mine", "editor"])
    }

    @Test func aPlaceWithoutAnOsmIdOpensAtItsPoint() {
        let snapshot = make([bookmark("1", ["externalIds": .object([:]), "lat": .number(1.5), "lng": .number(2.5)])])
        #expect(snapshot.places[0].path == "/place/coords/1.5/2.5")
    }

    @Test func snapshotSurvivesTheAppGroupFileFormat() throws {
        let snapshot = make([bookmark("1", ["frequentType": .string("home")]), bookmark("2", ["icon": .string("bus")])], [collection("a")])
        let decoded = try JSONDecoder().decode(PlatformSnapshot.self, from: JSONEncoder().encode(snapshot))
        #expect(decoded == snapshot)
    }
}

struct SessionStorageMigrationTests {
    private let server = URL(string: "https://migration.test.parchment.app")!

    @Test func movesALegacyTokenIntoTheSharedGroupOnce() {
        let storage = SecureSessionStorage()
        defer { storage.setToken(nil, for: server) }
        storage.legacy.setToken("old", for: server)
        #expect(storage.shared.token(for: server) == nil)
        #expect(storage.token(for: server) == "old")
        #expect(storage.shared.token(for: server) == "old")
        #expect(storage.legacy.token(for: server) == nil)
    }

    @Test func signingOutClearsTheSharedToken() {
        let storage = SecureSessionStorage()
        storage.setToken("t", for: server)
        #expect(storage.shared.token(for: server) == "t")
        storage.setToken(nil, for: server)
        #expect(storage.token(for: server) == nil)
    }
}

struct BoardRowsTests {
    private let now = Date(timeIntervalSince1970: 1_786_665_600)

    private func run(_ route: String, short: String, _ headsign: String, in minutes: Double) -> TransitDeparture {
        TransitDeparture(route: .init(id: route, shortName: short), departureAt: ISODate.format(now.addingTimeInterval(minutes * 60)),
                         headsign: headsign)
    }

    @Test func trainsNumberedOnOneRouteGetTheirOwnRows() {
        let rows = BoardRows.make([run("3", short: "3542", "New Haven", in: 4), run("3", short: "1544", "New Haven", in: 6)],
                                  now: now, unknownDirection: "", limit: 4)
        #expect(rows.map(\.route.shortName) == ["3542", "1544"])
        #expect(Set(rows.map(\.id)).count == 2)
    }

    @Test func soonestFirstWithTheNextRunsOfEachDirection() {
        let rows = BoardRows.make([run("A", short: "A", "Far Rockaway", in: 9), run("C", short: "C", "Euclid", in: 2),
                                   run("A", short: "A", "Far Rockaway", in: 3), run("A", short: "A", "Far Rockaway", in: 20)],
                                  now: now, unknownDirection: "", limit: 4)
        #expect(rows.map(\.headsign) == ["Euclid", "Far Rockaway"])
        #expect(rows[1].departures == [now.addingTimeInterval(180), now.addingTimeInterval(540)])
        #expect(BoardRows.changes(rows).first == now.addingTimeInterval(120))
    }

    @Test func laterEntriesDropRunsGoneByAndReorder() {
        let rows = BoardRows.make([run("A", short: "A", "Far Rockaway", in: 3), run("A", short: "A", "Far Rockaway", in: 9),
                                   run("C", short: "C", "Euclid", in: 5)],
                                  now: now, unknownDirection: "", limit: 4, runs: 2)
        let later = BoardRows.at(now.addingTimeInterval(4 * 60), rows, limit: 4)
        #expect(later.map(\.headsign) == ["Euclid", "Far Rockaway"])
        #expect(later[1].departures == [now.addingTimeInterval(540)])
        #expect(BoardRows.at(now.addingTimeInterval(600), rows, limit: 4).isEmpty)
    }
}

struct TripTimeTests {
    private func response(_ modes: [String?]) throws -> TripTime.Response {
        let segments = modes.map { $0.map { "{\"mode\":\"\($0)\"}" } ?? "{}" }.joined(separator: ",")
        let json = """
        {"trips":[{"trip":{"earliestStartTime":"2026-12-10T21:04:00Z","latestEndTime":"2026-12-10T21:41:00Z","segments":[\(segments)]}}]}
        """
        return try JSONDecoder().decode(TripTime.Response.self, from: Data(json.utf8))
    }

    @Test func transitTripNamesItsRideNotTheWalkToIt() throws {
        let trip = try #require(TripTime.first(try response(["walking", "subway", "walking"]), requested: "transit"))
        #expect(trip.mode == "subway")
        #expect(trip.duration == 37 * 60)
    }

    @Test func leaveInOnlyOnceTheWaitIsAMinute() throws {
        let trip = try #require(TripTime.first(try response(["walking"]), requested: "walking"))
        #expect(trip.mode == "walking")
        #expect(trip.leaveIn(now: trip.leave.addingTimeInterval(-30)) == nil)
        #expect(trip.leaveIn(now: trip.leave.addingTimeInterval(-5 * 60)) == 5)
    }
}

struct TripTimeReloadTests {
    @Test func reloadsEvery30MinutesByDayAndEvery2HoursOvernight() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let noon = Date(timeIntervalSince1970: 1_786_665_600 + 12 * 3600)
        let night = Date(timeIntervalSince1970: 1_786_665_600 + 2 * 3600)
        #expect(TripTimeReload.next(after: noon, calendar: calendar) == noon.addingTimeInterval(1800))
        #expect(TripTimeReload.next(after: night, calendar: calendar) == night.addingTimeInterval(7200))
    }
}

struct PlatformDonationsTests {
    private let snapshot = PlatformSnapshot(
        server: URL(string: "https://api.parchment.app")!, userId: "u", units: .metric,
        frequents: [.init(id: "home", type: "home", name: "Home", coordinates: Coordinates(lat: 35.2200, lng: -80.8400), path: "/h")],
        places: [.init(id: "cafe", name: "Cafe", coordinates: Coordinates(lat: 35.2210, lng: -80.8400), path: "/c")]
    )

    @Test func aTripEndingAtASavedPlaceIsDonatedForIt() {
        #expect(PlatformDonations.place(near: Coordinates(lat: 35.2203, lng: -80.8400), in: snapshot)?.id == "home")
        #expect(PlatformDonations.place(near: Coordinates(lat: 35.2208, lng: -80.8400), in: snapshot)?.id == "cafe")
    }

    @Test func aTripEndingElsewhereIsNot() {
        #expect(PlatformDonations.place(near: Coordinates(lat: 35.2300, lng: -80.8400), in: snapshot) == nil)
    }
}

struct SharedItemTests {
    @Test func appleMapsVCardCarriesItsLink() {
        let card = """
        BEGIN:VCARD
        VERSION:3.0
        N:;Joe Coffee;;;
        item1.URL;type=pref:http://maps.apple.com/?ll=40.742\\,-73.995&q=Joe%20Coffee
        item1.X-ABLabel:map url
        END:VCARD
        """
        #expect(SharedItem.from(vCard: card) == .link(URL(string: "http://maps.apple.com/?ll=40.742,-73.995&q=Joe%20Coffee")!))
    }

    @Test func textWithALinkSharesTheLink() {
        #expect(SharedItem.from(text: "Meet here https://maps.app.goo.gl/abc123 at 6") == .link(URL(string: "https://maps.app.goo.gl/abc123")!))
    }

    @Test func plainTextStaysText() {
        #expect(SharedItem.from(text: "  1600 Amphitheatre Pkwy  ") == .text("1600 Amphitheatre Pkwy"))
        #expect(SharedItem.from(text: "   ") == nil)
    }
}

struct PendingSharesTests {
    @Test func aQueuedShareSavesAsAPinAtItsPoint() {
        let place = PendingSharesService.place(PendingShare(name: "Joe Coffee", coordinates: Coordinates(lat: 40.742, lng: -73.995),
                                                            collectionId: "c1"))
        #expect(place.name?.value == "Joe Coffee")
        #expect(place.geometry?.value.center == Coordinates(lat: 40.742, lng: -73.995))
        #expect(place.id == "coords/40.742/-73.995")
    }

    @Test func mapLinkWithoutAPointHasNoCoordinates() throws {
        let link = try JSONDecoder().decode(MapLink.self, from: Data(#"{"intent":"place","query":"1600 Amphitheatre"}"#.utf8))
        #expect(link.coordinates == nil)
        #expect(link.query == "1600 Amphitheatre")
    }
}
