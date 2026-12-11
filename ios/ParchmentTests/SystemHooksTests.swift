import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func route(_ id: String, name: String?, _ fields: [String: JSONValue] = [:]) -> SavedRoute {
    var row: [String: JSONValue] = ["id": .string(id), "scheme": .string("server-key")]
    row.merge(fields) { _, new in new }
    var route = SavedRoute(json: .object(row))!
    route.metadata = CollectionMetadata(name: name)
    return route
}

private func canvas(_ id: String, name: String?, _ fields: [String: JSONValue] = [:]) -> SavedCanvas {
    var row: [String: JSONValue] = ["id": .string(id), "scheme": .string("server-key")]
    if let name { row["name"] = .string(name) }
    row.merge(fields) { _, new in new }
    return SavedCanvas(json: .object(row))!
}

private func search(_ query: String, _ fields: [String: JSONValue] = [:]) -> RecentSearchEntry {
    var row: [String: JSONValue] = ["query": .string(query), "at": .number(1)]
    row.merge(fields) { _, new in new }
    return RecentSearchEntry(row)
}

@MainActor
struct SpotlightEntriesTests {
    @Test func routesKeepNamedActiveOnes() {
        let entries = SpotlightEntries.routes([
            route("r1", name: "Greenway loop"),
            route("r2", name: "  "),
            route("r3", name: "Old commute", ["archivedAt": .string("2026-01-01")]),
        ])
        #expect(entries == [.init(path: RouteParser.path(for: .routeDetail(id: "r1")), title: "Greenway loop", kind: .route)])
    }

    @Test func canvasesSkipArchivedAndUnreadable() {
        var locked = canvas("c3", name: "Locked")
        locked.undecryptable = true
        let entries = SpotlightEntries.canvases([canvas("c1", name: "Trip plan"), canvas("c2", name: "Old", ["archivedAt": .string("x")]), locked])
        #expect(entries.map(\.title) == ["Trip plan"])
        #expect(entries.first?.path == RouteParser.path(for: .canvasEditor(id: "c1")))
    }

    @Test func recentsOpenTheirResultsOnceEachAndSkipAsk() {
        let entries = SpotlightEntries.recents([
            search("ramen"),
            search("Ramen "),
            search("is it open?", ["kind": .string("ask")]),
            search("Coffee", ["kind": .string("category"), "categoryId": .string("cafe")]),
        ])
        #expect(entries.map(\.title) == ["ramen", "Coffee"])
        #expect(entries[0].path == RouteParser.path(for: SearchResults.route(query: "ramen")))
        #expect(entries[1].path == RouteParser.path(for: SearchResults.route(categoryId: "cafe", categoryName: "Coffee")))
    }

    @Test func recentsAreCapped() {
        let many = (0..<50).map { search("query \($0)") }
        #expect(SpotlightEntries.recents(many).count == SpotlightEntries.recentLimit)
    }
}

@MainActor
struct QuickActionsTests {
    private let snapshot = PlatformSnapshot(
        server: ServerPreset.production.url, userId: "u", units: .metric, mode: "walking",
        frequents: ["home", "work", "school"].map {
            .init(id: $0, type: $0, name: $0.capitalized, coordinates: Coordinates(lat: 1, lng: 2), path: "/place/coords/1/2")
        }
    )

    @Test func frequentsFillTheTwoDynamicSlots() {
        let items = QuickActions.items(snapshot)
        #expect(items.map(\.localizedTitle) == ["Directions to Home", "Directions to Work"])
        let link = items.first.flatMap(QuickActions.link)
        #expect(link.flatMap(AppLinks.destination) == .init(coordinates: Coordinates(lat: 1, lng: 2), name: "Home", mode: "walking"))
    }

    @Test func signedOutHasNoDynamicActions() {
        #expect(QuickActions.items(nil).isEmpty)
    }
}

struct ZipReadTests {
    /// One local header and its central directory entry, as `zip` writes them (CRC left 0, which the reader ignores).
    private func archive(name: String, contents: Data, deflate: Bool) -> Data {
        let stored = deflate ? (try! (contents as NSData).compressed(using: .zlib) as Data) : contents
        func le(_ value: Int, _ width: Int) -> [UInt8] { (0..<width).map { UInt8((value >> (8 * $0)) & 0xFF) } }
        let nameBytes = Array(name.utf8)
        let method = deflate ? 8 : 0
        var bytes: [UInt8] = le(0x0403_4B50, 4) + le(20, 2) + le(0, 2) + le(method, 2) + le(0, 4) + le(0, 4)
            + le(stored.count, 4) + le(contents.count, 4) + le(nameBytes.count, 2) + le(0, 2) + nameBytes + Array(stored)
        let central = bytes.count
        bytes += le(0x0201_4B50, 4) + le(20, 2) + le(20, 2) + le(0, 2) + le(method, 2) + le(0, 4) + le(0, 4)
            + le(stored.count, 4) + le(contents.count, 4) + le(nameBytes.count, 2) + le(0, 2) + le(0, 2) + le(0, 2) + le(0, 2)
            + le(0, 4) + le(0, 4) + nameBytes
        let size = bytes.count - central
        bytes += le(0x0605_4B50, 4) + le(0, 2) + le(0, 2) + le(1, 2) + le(1, 2) + le(size, 4) + le(central, 4) + le(0, 2)
        return Data(bytes)
    }

    private let kml = Data("""
    <kml><Document><Placemark><name>Pier</name><Point><coordinates>-73.99,40.70</coordinates></Point></Placemark></Document></kml>
    """.utf8)

    @Test func readsStoredAndDeflatedEntries() {
        #expect(ZipRead.firstEntry(archive(name: "doc.kml", contents: kml, deflate: false), withExtension: "kml") == kml)
        #expect(ZipRead.firstEntry(archive(name: "files/doc.kml", contents: kml, deflate: true), withExtension: "kml") == kml)
    }

    @Test func noMatchingEntryOrNotAZip() {
        #expect(ZipRead.firstEntry(archive(name: "image.png", contents: kml, deflate: false), withExtension: "kml") == nil)
        #expect(ZipRead.firstEntry(kml, withExtension: "kml") == nil)
    }

    @Test func kmzImportsItsKml() throws {
        let result = try GeoRead.importData(archive(name: "doc.kml", contents: kml, deflate: true), filename: "Harbor.kmz")
        #expect(result.format == .kml)
        #expect(GeoRead.baseName(result.filename) == "Harbor")
        #expect(result.collection["features"]?.arrayValue?.count == 1)
    }

    @Test func kmzWithoutKmlSaysSo() {
        #expect(throws: GeoRead.ImportError(key: "badKml")) {
            try GeoRead.importData(archive(name: "readme.txt", contents: kml, deflate: false), filename: "Harbor.kmz")
        }
    }
}

struct ContactAddressTests {
    @Test func joinsTheFieldsIntoOneLine() {
        #expect(ContactAddress.line(street: "1 Infinite Loop\nSuite 2", city: "Cupertino", region: "CA", postcode: "95014", country: "United States")
            == "1 Infinite Loop, Suite 2, Cupertino, CA 95014, United States")
    }

    @Test func skipsEmptyFieldsAndStrayCommas() {
        #expect(ContactAddress.line(street: "Calle Mayor 5,", city: " Madrid ", region: "", postcode: "28013", country: "") == "Calle Mayor 5, Madrid, 28013")
        #expect(ContactAddress.line(street: "", city: "", region: " ", postcode: "", country: "") == nil)
    }
}

struct VisualPlaceMatchTests {
    private func place(_ name: String, collections: [String] = []) -> PlaceEntity {
        PlaceEntity(PlatformSnapshot.Place(id: name, name: name, coordinates: Coordinates(lat: 0, lng: 0), path: "/", collections: collections))
    }

    @Test func exactNamesRankAboveCollections() {
        let places = [place("Joe Coffee", collections: ["coffee"]), place("Blue Bottle Coffee"), place("Library")]
        let matched = VisualPlaceMatch.places(places, labels: ["Blue Bottle Coffee", "coffee"])
        #expect(matched.map(\.name) == ["Blue Bottle Coffee", "Joe Coffee"])
    }

    @Test func ignoresCaseAccentsAndShortLabels() {
        let matched = VisualPlaceMatch.places([place("Café Grumpy"), place("Park")], labels: ["cafe grumpy", "pa"])
        #expect(matched.map(\.name) == ["Café Grumpy"])
    }

    @Test func nothingNamedNothingReturned() {
        #expect(VisualPlaceMatch.places([place("Library")], labels: ["tree", "sky"]).isEmpty)
    }
}

@MainActor
struct HandoffLinksTests {
    @Test func pagesContinueOnTheWebOrigin() {
        let server = ServerPreset.production.url
        let origin = ServerPreset.webOrigin(for: server)
        let place = AppRoute.placeCoords(lat: 40.7, lng: -74)
        #expect(HandoffLinks.webpageURL(for: place, server: server)?.absoluteString
            == origin.absoluteString.trimmingCharacters(in: ["/"]) + RouteParser.path(for: place))
        #expect(HandoffLinks.webpageURL(for: .canvasEditor(id: "c1"), server: server)?.path() == "/canvases/c1")
    }

    @Test func otherPagesDontHandOff() {
        #expect(HandoffLinks.webpageURL(for: .map, server: ServerPreset.production.url) == nil)
        #expect(HandoffLinks.webpageURL(for: .settings, server: ServerPreset.production.url) == nil)
    }
}
