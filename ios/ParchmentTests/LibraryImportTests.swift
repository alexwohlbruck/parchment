import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's google-maps-url, google-takeout and import-review tests, then a Takeout zip and an Apple Maps guide run
/// through the import against recorded server answers.
nonisolated enum ImportFixture {
    static let folder = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appending(path: "Fixtures/library-import")

    static func data(_ name: String) -> Data { try! Data(contentsOf: folder.appending(path: name)) }

    static func json(_ name: String) -> JSONValue { try! JSONDecoder().decode(JSONValue.self, from: data(name)) }

    static func body(_ request: URLRequest) -> JSONValue? {
        var data = request.httpBody
        if data == nil, let stream = request.httpBodyStream {
            stream.open()
            defer { stream.close() }
            var bytes = Data(), buffer = [UInt8](repeating: 0, count: 4096)
            while stream.hasBytesAvailable {
                let read = stream.read(&buffer, maxLength: buffer.count)
                guard read > 0 else { break }
                bytes.append(buffer, count: read)
            }
            data = bytes
        }
        return data.flatMap { try? JSONDecoder().decode(JSONValue.self, from: $0) }
    }
}

struct GoogleMapsUrlTests {
    @Test func readsTheCidFromTheHexFeatureId() {
        let url = "https://www.google.com/maps/place/Katz's+Delicatessen/data=!4m2!3m1!1s0x89c2598b4a8b9f15:0x3a7a2c1ff0c3d9f4"
        #expect(GoogleMapsUrl.read(url) == .init(cid: String(UInt64(0x3a7a_2c1f_f0c3_d9f4))))
    }

    @Test func readsACidLinkAsIs() {
        #expect(GoogleMapsUrl.read("http://maps.google.com/?cid=4214305287469451764") == .init(cid: "4214305287469451764"))
    }

    @Test func readsADroppedPinAsCoordinates() {
        #expect(GoogleMapsUrl.read("https://www.google.com/maps/search/40.7223431,-73.987353") == .init(lat: 40.7223431, lng: -73.987353))
        #expect(GoogleMapsUrl.read("https://maps.google.com/?q=-33.8568,151.2153") == .init(lat: -33.8568, lng: 151.2153))
    }

    @Test func givesNothingForALinkItCannotPlace() {
        #expect(GoogleMapsUrl.read("https://www.google.com/maps/search/pizza") == .init())
        #expect(GoogleMapsUrl.read("not a url") == .init())
        #expect(GoogleMapsUrl.read("http://maps.google.com/?q=0,0") == .init())
    }
}

struct GoogleTakeoutTests {
    static let listCsv = [
        "Title,Note,URL,Tags,Comment",
        ",,,,",
        #""Katz's Delicatessen","Pastrami, obviously",https://www.google.com/maps/place/Katz's+Delicatessen/data=!4m2!3m1!1s0x89c2598b4a8b9f15:0x10,,"#,
        #""40.7128,-74.006",,"https://www.google.com/maps/search/40.7128,-74.006",,"#,
    ].joined(separator: "\n")

    static let starred = #"""
    {"type":"FeatureCollection","features":[
      {"type":"Feature","geometry":{"type":"Point","coordinates":[-73.987353,40.7223431]},
       "properties":{"google_maps_url":"http://maps.google.com/?cid=42","location":{"name":"Russ & Daughters","address":"179 E Houston St"}}},
      {"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},
       "properties":{"google_maps_url":"http://maps.google.com/?cid=43","location":{"name":"No position"}}},
      {"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},
       "properties":{"google_maps_url":"http://maps.google.com/?q=0,0","location":{"name":"Pin at 0,0"}}}
    ]}
    """#

    static let labeled = #"""
    {"type":"FeatureCollection","features":[
      {"type":"Feature","geometry":{"coordinates":[-80.84,35.22]},"properties":{"name":"Home","address":"1 Main St"}},
      {"type":"Feature","geometry":{"coordinates":[-80.85,35.23]},"properties":{"name":"Climbing gym","address":"2 Rock Rd"}}
    ]}
    """#

    static let reviews = #"{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"coordinates":[1,2]},"properties":{"google_maps_url":"x","five_star_rating_published":5}}]}"#

    @Test func turnsEachSavedListCsvIntoAListNamedAfterTheFile() {
        let lists = GoogleTakeout.read([.init(path: "Takeout/Saved/Want to go.csv", text: Self.listCsv)]).lists
        #expect(lists.count == 1)
        #expect(lists[0].name == "Want to go")
        #expect(lists[0].entries.map(\.name) == ["Katz's Delicatessen", "40.7128,-74.006"])
        #expect(lists[0].entries[0].note == "Pastrami, obviously")
        #expect(lists[0].entries[0].googleCid == "16")
        #expect(lists[0].entries[1].lat == 40.7128 && lists[0].entries[1].lng == -74.006 && lists[0].entries[1].pin)
    }

    @Test func readsStarredPlacesWithTheirPositionLeavingOutZeroZero() {
        let list = GoogleTakeout.read([.init(path: "Takeout/Maps (your places)/Saved Places.json", text: Self.starred)]).lists[0]
        #expect(list.kind == .starred)
        let first = list.entries[0]
        #expect(first.name == "Russ & Daughters" && first.googleCid == "42" && first.address == "179 E Houston St")
        #expect(first.lat == 40.7223431 && first.lng == -73.987353 && !first.pin)
        #expect(list.entries[1].googleCid == "43" && list.entries[1].lat == nil)
        #expect(list.entries[2] == ImportEntry(key: list.entries[2].key, name: "Pin at 0,0"))
    }

    @Test func readsLabeledPlacesAsHomeWorkOrACustomLabel() {
        let source = GoogleTakeout.read([.init(path: "Takeout/Maps/My labeled places/Labeled places.json", text: Self.labeled)])
        #expect(source.lists.isEmpty)
        #expect(source.labeled.map { [$0.name, $0.label.rawValue] } == [["Home", "home"], ["Climbing gym", "custom"]])
    }

    @Test func skipsReviewsAndFilesItDoesNotKnow() {
        let source = GoogleTakeout.read([
            .init(path: "Takeout/Maps (your places)/Reviews.json", text: Self.reviews),
            .init(path: "Takeout/archive_browser.json", text: #"{"not":"geo"}"#),
            .init(path: "Takeout/Other.csv", text: "a,b\n1,2"),
        ])
        #expect(source == ImportSource())
    }

    @Test func opensATakeoutZip() throws {
        let files = try GoogleTakeout.files([("takeout.zip", ImportFixture.data("takeout.zip"))])
        #expect(files.map(\.path) == [
            "Takeout/Saved/Want to go.csv", "Takeout/Maps (your places)/Saved Places.json",
            "Takeout/Maps/My labeled places/Labeled places.json", "Takeout/Maps (your places)/Reviews.json", "Takeout/archive_browser.json",
        ])
        let source = GoogleTakeout.read(files)
        #expect(source.lists.map(\.kind) == [.list, .starred])
        #expect(source.lists[0].entries.map(\.name) == ["Katz's Delicatessen", "40.7128,-74.006", "Veselka"])
        #expect(source.labeled.count == 2)
    }

    @Test func refusesAFileThatIsNotAZip() throws {
        #expect(throws: GoogleTakeout.UnreadableArchive.self) { try GoogleTakeout.files([("takeout.zip", Data("nope".utf8))]) }
        #expect(try GoogleTakeout.files([("notes.txt", Data("x".utf8))]).isEmpty)
    }
}

struct ImportReviewTests {
    let list = ImportList(key: "l", name: "Trip", kind: .list, entries: [
        ImportEntry(key: "a", name: "A", googleCid: "1"), ImportEntry(key: "b", name: "B", lat: 10, lng: 20),
        ImportEntry(key: "c", name: "C", lat: 12, lng: 22), ImportEntry(key: "d", name: "D"),
    ])

    func resolved(_ key: String, _ status: ImportStatus, _ lat: Double = 0, _ lng: Double = 0) -> ResolvedCandidate {
        ResolvedCandidate(key: key, status: status, place: status == .missing ? nil : ImportedPlace(externalIds: ["osm": key], name: key, lat: lat, lng: lng))
    }

    @Test func countsFoundGuessedAndMissingTreatingUnresolvedAsMissing() {
        let byKey = ["a": resolved("a", .guessed), "b": resolved("b", .matched), "c": resolved("c", .located)]
        #expect(ImportReview.count(list, byKey) == .init(total: 4, found: 2, guessed: 1, missing: 1))
    }

    @Test func averagesPlacedEntriesAndIgnoresGuesses() {
        let byKey = ["a": resolved("a", .guessed, 50, 50), "b": resolved("b", .matched, 10, 20), "c": resolved("c", .located, 12, 22)]
        #expect(ImportReview.placedCenter(list.entries, byKey) == Coordinates(lat: 11, lng: 21))
        #expect(ImportReview.placedCenter(list.entries, [:]) == nil)
    }

    @Test func putsEntriesWithCoordinatesFirst() {
        #expect(ImportReview.resolveOrder(list).map(\.key) == ["b", "c", "a", "d"])
    }

    @Test func putsTheListsWithTheMostCoordinatesFirst() {
        let bare = ImportList(key: "bare", name: "Bare", kind: .list, entries: [ImportEntry(key: "x", name: "X")])
        #expect(ImportReview.listOrder([bare, list]).map(\.key) == ["l", "bare"])
    }

    @Test func givesEachCityItsOwnAnchorBiggestFirstIgnoringGuesses() {
        let entries = ["n1", "n2", "c1", "g"].map { ImportEntry(key: $0, name: $0) }
        let byKey = ["n1": resolved("n1", .matched, 40.72, -73.99), "n2": resolved("n2", .located, 40.78, -73.96),
                     "c1": resolved("c1", .matched, 41.88, -87.63), "g": resolved("g", .guessed, 34.05, -118.24)]
        let anchors = ImportReview.searchAnchors(entries, byKey, fallback: Coordinates(lat: 40.73, lng: -73.99))
        #expect(anchors.count == 2)
        #expect(abs(anchors[0].lat - 40.75) < 0.01)
        #expect(anchors[1] == Coordinates(lat: 41.88, lng: -87.63))
        let london = ImportReview.searchAnchors(entries, byKey, fallback: Coordinates(lat: 51.5, lng: -0.12))
        #expect(london.last == Coordinates(lat: 51.5, lng: -0.12))
    }
}

/// The import's endpoints: each resolve batch answered from the recorded answers, the guide from its recording.
nonisolated final class FakeImportServer: @unchecked Sendable {
    private let lock = NSLock()
    private let answers = ImportFixture.json("resolve-answers.json")["answers"]!.objectValue!
    private let guide = JSONText.string(ImportFixture.json("apple-guide.json"))
    private(set) var bodies: [JSONValue] = []
    var guideStatus = 200

    func reply(_ request: URLRequest) -> StubServer.Reply {
        lock.withLock {
            if request.url!.path().hasSuffix("library/import/apple-guide") {
                return guideStatus == 200 ? .init(json: guide) : .init(status: guideStatus, json: #"{"message":"Not a guide"}"#)
            }
            let body = ImportFixture.body(request) ?? .null
            bodies.append(body)
            let keys = body["places"]?.arrayValue?.compactMap { $0["key"]?.stringValue } ?? []
            let answered = keys.map { key in answers[key] ?? ["key": .string(key), "status": "missing", "place": .null] }
            return .init(json: JSONText.string(.array(answered)))
        }
    }
}

@MainActor
struct LibraryImportModelTests {
    func model(guideStatus: Int = 200) -> (LibraryImportModel, FakeImportServer) {
        let fake = FakeImportServer()
        fake.guideStatus = guideStatus
        let (api, _) = StubServer.client { fake.reply($0) }
        api.baseURL = URL(string: "http://localhost:5000")!
        let model = LibraryImportModel(service: LibraryImportService(api: api), mapCenter: { Coordinates(lat: 40.73, lng: -73.99) })
        return (model, fake)
    }

    @Test func readsATakeoutZipIntoListsToReview() async {
        let (model, fake) = model()
        await model.importGoogleTakeout([("takeout.zip", ImportFixture.data("takeout.zip"))])
        #expect(model.step == .review)
        #expect(model.failure == nil)
        #expect(model.lists.map(LibraryImportModel.listName) == ["Want to go", t("libraryImport.starred")])
        #expect(model.selectedLists == Set(model.lists.map(\.key)))
        #expect(model.counts(model.lists[0]) == .init(total: 3, found: 2, guessed: 1, missing: 0))
        #expect(model.counts(model.lists[1]) == .init(total: 3, found: 2, guessed: 0, missing: 1))
        #expect(model.selectedGuessed == 1)
        #expect(model.labeled.map(\.name) == ["Home", "Climbing gym"])
        #expect(model.progress == .init(done: 6, total: 6))
        let bodies = fake.bodies
        #expect(bodies.allSatisfy { $0["near"]?["lat"]?.numberValue != nil })
        #expect(bodies.flatMap { $0["places"]?.arrayValue ?? [] }.count == 6)
    }

    @Test func saysWhenATakeoutHasNoSavedPlaces() async {
        let (model, _) = model()
        await model.importGoogleTakeout([("Reviews.json", Data(GoogleTakeoutTests.reviews.utf8))])
        #expect(model.step == .pick)
        #expect(model.failure == .empty)
        await model.importGoogleTakeout([("takeout.zip", Data("broken".utf8))])
        #expect(model.failure == .unreadable)
    }

    @Test func readsAnAppleGuideThroughTheServer() async {
        let (model, _) = model()
        await model.importAppleGuide("https://guides.apple.com/?ug=abc")
        #expect(model.step == .review)
        #expect(model.lists.map(LibraryImportModel.listName) == ["Lisbon weekend"])
        #expect(model.counts(model.lists[0]) == .init(total: 3, found: 2, guessed: 0, missing: 1))
    }

    @Test func callsARefusedGuideLinkABadLink() async {
        let (model, _) = model(guideStatus: 400)
        await model.importAppleGuide("https://example.com")
        #expect(model.step == .pick)
        #expect(model.failure == .badLink)
    }

    @Test func summarisesWhatWasImported() {
        #expect(LibraryImportPage.headline(.init(lists: 2, places: 3, frequents: 1)) == t("libraryImport.done.places", ["count": 4], count: 4))
        #expect(LibraryImportPage.headline(.init(alreadySaved: 2)) == t("libraryImport.done.nothingNew"))
        #expect(LibraryImportPage.headline(.init()) == t("libraryImport.done.none"))
        #expect(LibraryImportPage.details(.init(lists: 1, places: 3, notFound: 2))
            == t("libraryImport.done.lists", ["count": 1], count: 1) + " · " + t("libraryImport.done.notFound", ["count": 2], count: 2))
        #expect(LibraryImportPage.details(.init()) == nil)
    }

    @Test func talliesNoteOutcomesInTheOrderTheyCame() {
        #expect(ImportNotesPicker.tally([.noted, .mapped, .noted])
            == t("libraryImport.notes.outcomes.noted", ["count": 2], count: 2) + " · " + t("libraryImport.notes.outcomes.mapped", ["count": 1], count: 1))
    }
}
