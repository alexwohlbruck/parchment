import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

private let seed = Data((0..<32).map { UInt8(($0 * 37 + 11) % 256) })
private let userId = "u-fixture-0000000000000001"

private func route(_ fields: [String: JSONValue]) -> SavedRoute {
    SavedRoute(json: .object(["id": .string("r1"), "mode": .string("cycling")].merging(fields) { $1 }))!
}

private func sealed(_ record: LibraryCrypto.Record, _ text: String, id: String = "r1") throws -> JSONValue {
    .string(try LibraryCrypto.sealRecord(record, plaintext: text, seed: seed, userId: userId, id: id))
}

struct RouteEnvelopeTests {
    @Test func opensMetadataForEveryScheme() throws {
        let shareable = route(["scheme": "server-key", "metadataEncrypted": try sealed(.routeMetadata, #"{"name":"Creek loop","description":"Easy"}"#),
                               "body": ["geometry": [[2, 1], [2.1, 1.1]], "name": "Old name"]])
        let opened = RouteEnvelope.hydrate(shareable, seed: seed, userId: userId)
        #expect(opened.name == "Creek loop")
        #expect(opened.description == "Easy")
        #expect(RouteEnvelope.body(opened)?.geometry.count == 2)
        #expect(!opened.isUnreadable)
    }

    @Test func opensAPrivateBodyOnlyWithTheKeys() throws {
        let row = route(["scheme": "user-e2ee", "body": .null, "metadataEncrypted": try sealed(.routeMetadata, #"{"name":"Secret"}"#),
                         "bodyEncrypted": try sealed(.routeBody, #"{"waypoints":[],"geometry":[[2,1],[3,1]],"stats":{"distance":900,"duration":120}}"#)])
        let opened = RouteEnvelope.hydrate(row, seed: seed, userId: userId)
        #expect(RouteEnvelope.stats(opened).distance == 900)
        #expect(RouteEnvelope.distance(opened) == 900)
        let locked = RouteEnvelope.hydrate(row, seed: nil, userId: userId)
        #expect(locked.isUnreadable)
        #expect(locked.name == nil)
        #expect(RouteEnvelope.body(locked) == nil)
    }

    @Test func fallsBackToTheBodysName() {
        let opened = RouteEnvelope.hydrate(route(["body": ["name": "From the body", "geometry": []]]), seed: nil, userId: userId)
        #expect(opened.name == "From the body")
    }

    @Test func neverPersistsWhatItOpened() throws {
        let row = route(["scheme": "user-e2ee", "metadataEncrypted": try sealed(.routeMetadata, #"{"name":"Secret"}"#),
                         "bodyEncrypted": try sealed(.routeBody, #"{"geometry":[[2,1],[3,1]]}"#)])
        let stored = RouteEnvelope.persistable(RouteEnvelope.hydrate(row, seed: seed, userId: userId))
        #expect(stored.name == nil && stored.openedBody == nil)
        #expect(!JSONText.string(stored.json).contains("Secret"))
    }

    @Test func statsFallBackToTheRowsColumns() {
        let stats = RouteEnvelope.stats(route(["distance": 5000, "duration": 1200, "elevationGain": 40]))
        #expect(stats == .init(distance: 5000, duration: 1200, elevationGain: 40, elevationLoss: nil))
    }

    @Test func distanceSortsStablyAndFlips() {
        let routes = [route(["id": "a", "distance": 300]), route(["id": "b", "distance": 100]), route(["id": "c", "distance": 300])]
        #expect(RouteEnvelope.sorted(routes, by: .init(by: .distance, order: .ascending)).map(\.id) == ["b", "a", "c"])
        #expect(RouteEnvelope.sorted(routes, by: .init(by: .distance, order: .descending)).map(\.id) == ["a", "c", "b"])
        #expect(LibrarySort.next(.init(by: .distance, order: .descending), picking: .distance).order == .ascending)
    }
}

struct RouteGpxTests {
    private let body = RouteBody(waypoints: [.init(lat: 1, lng: 2, name: "Trailhead"), .init(lat: 1.1, lng: 2.1)],
                                 geometry: [[2, 1], [2.05, 1.02], [2.1, 1.1]], elevation: [100, 120, 110.5],
                                 stats: .init(distance: 1234.5, duration: 600))

    /// Written by the web's `routeGpx` for the same route.
    @Test func matchesTheWebsExport() {
        let gpx = RouteGpx.gpx(name: "Creek & ridge", description: #"Up "the" hill"#, mode: "cycling", body: body)
        #expect(gpx == "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Parchment\" xmlns=\"http://www.topografix.com/GPX/1/1\"><metadata><name>Creek &amp; ridge</name></metadata><rte><name>Creek &amp; ridge</name><rtept lat=\"1\" lon=\"2\"><name>Trailhead</name></rtept><rtept lat=\"1.1\" lon=\"2.1\"></rtept></rte><trk><name>Creek &amp; ridge</name><trkseg><trkpt lat=\"1\" lon=\"2\"><ele>100</ele></trkpt><trkpt lat=\"1.02\" lon=\"2.05\"><ele>120</ele></trkpt><trkpt lat=\"1.1\" lon=\"2.1\"><ele>110.5</ele></trkpt></trkseg></trk></gpx>\n")
    }

    @Test func aSinglePointHasNoTrack() {
        var single = body
        single.geometry = [[2, 1]]
        single.elevation = nil
        #expect(!RouteGpx.gpx(name: "Creek & ridge", description: nil, mode: "cycling", body: single).contains("<trk>"))
    }

    @Test func toGpxWritesPointsAsWaypointsAndAreasAsTracks() {
        let gpx = GeoWrite.toGpx([
            GeoFeature(geometry: .point([-73.98, 40.75]), properties: ["name": "Lunch & coffee"]),
            GeoFeature(geometry: .polygon([[[0, 0], [4, 0], [4, 4], [0, 0]]]), properties: ["title": "Park"]),
        ])
        #expect(gpx == "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Parchment\" xmlns=\"http://www.topografix.com/GPX/1/1\"><wpt lat=\"40.75\" lon=\"-73.98\"><name>Lunch &amp; coffee</name></wpt><trk><name>Park</name><trkseg><trkpt lat=\"0\" lon=\"0\"></trkpt><trkpt lat=\"0\" lon=\"4\"></trkpt><trkpt lat=\"4\" lon=\"4\"></trkpt><trkpt lat=\"0\" lon=\"0\"></trkpt></trkseg></trk></gpx>\n")
    }

    @Test func routeTrackKeepsElevationOnlyWhenAligned() {
        #expect(ExportGeo.routeTrack(name: "R", description: nil, mode: "walking", body: body).geometry == .lineString([[2, 1, 100], [2.05, 1.02, 120], [2.1, 1.1, 110.5]]))
        var short = body
        short.elevation = [1]
        #expect(ExportGeo.routeTrack(name: "R", description: nil, mode: "walking", body: short).geometry == .lineString([[2, 1], [2.05, 1.02], [2.1, 1.1]]))
    }

    @Test func filenamesFoldAccents() {
        #expect(GeoWrite.filename("Café — Crème Brûlée!", extension: "gpx") == "cafe-creme-brulee.gpx")
        #expect(GeoWrite.filename("???", extension: "gpx") == "parchment.gpx")
    }
}

struct SavedTripTests {
    private let request: [String: JSONValue] = SavedTrips.requestQuery([
        "wp": ["35.1,-80.8,Home", "35.2,-80.9,Work"], "mode": "transit", "pt": "x", "st": "y", "depart": .null,
    ])

    @Test func requestDropsTheCopysAddress() {
        #expect(request == ["wp": ["35.1,-80.8,Home", "35.2,-80.9,Work"], "mode": "transit"])
    }

    /// The web's `savedTripKey` for the same trip.
    @Test func keyMatchesTheWeb() {
        let key = SavedTrips.key(request: request, segments: [SignatureSegment(mode: "walking"), SignatureSegment(mode: "transit", lineName: "Blue")],
                                 startTime: "2026-03-04T14:05:00.000Z")
        #expect(key == "35.1,-80.8,Home|35.2,-80.9,Work#blue#1772633100000")
    }

    @Test func endpointsNameTheFirstAndLastStops() {
        let endpoints = SavedTrips.endpoints(request)
        #expect(endpoints.from == "Home" && endpoints.to == "Work")
    }

    @Test func bodyNeedsOnlyTheTripsIdAndTimes() throws {
        let json = try JSONValue(text: #"{"request":{"wp":["1,2"]},"trip":{"id":"t1","startTime":"2026-03-04T14:05:00.000Z","endTime":"2026-03-04T14:40:00.000Z","segments":[{"x":1}]}}"#)
        let body = try #require(SavedTrips.parseBody(json))
        #expect(body.tripId == "t1")
        #expect(body.trip["segments"] != nil)
        #expect(SavedTrips.parseBody(try JSONValue(text: #"{"trip":{"id":"t1"}}"#)) == nil)
        #expect(try JSONValue(text: SavedTrips.bodyText(body)) == json)
    }

    @Test func showsTheDayAndTimeRange() throws {
        let body = SavedTripBody(request: [:], trip: [:], tripId: "t", startTime: "2026-03-04T14:05:00.000Z", endTime: "2026-03-04T14:40:00.000Z")
        let when = SavedTrips.when(body, locale: Locale(identifier: "en_US"), timeZone: TimeZone(identifier: "UTC")!)
        let spaced = when.map { String($0.unicodeScalars.map { CharacterSet.whitespaces.contains($0) ? " " : Character($0) }) }
        #expect(spaced == "Wed, Mar 4 · 2:05 – 2:40 PM")
    }

    @Test func opensBothEnvelopesOrLeavesThemEmpty() throws {
        let trip = SavedTrip(json: .object([
            "id": "t1",
            "metadataEncrypted": try sealed(.tripMetadata, #"{"name":"Commute"}"#, id: "t1"),
            "bodyEncrypted": try sealed(.tripBody, #"{"request":{},"trip":{"id":"x","startTime":"2026-03-04T14:05:00Z","endTime":"2026-03-04T14:40:00Z"}}"#, id: "t1"),
        ]))!
        let opened = SavedTripsService.open(trip, seed: seed, userId: userId)
        #expect(opened.name == "Commute" && opened.body?.tripId == "x")
        let other = SavedTripsService.open(trip, seed: Data(repeating: 9, count: 32), userId: userId)
        #expect(other.name == nil && other.body == nil)
    }
}

extension JSONValue: @retroactive ExpressibleByStringLiteral, @retroactive ExpressibleByIntegerLiteral,
    @retroactive ExpressibleByFloatLiteral, @retroactive ExpressibleByArrayLiteral, @retroactive ExpressibleByDictionaryLiteral {
    public init(stringLiteral value: String) { self = .string(value) }
    public init(integerLiteral value: Int) { self = .number(Double(value)) }
    public init(floatLiteral value: Double) { self = .number(value) }
    public init(arrayLiteral elements: JSONValue...) { self = .array(elements) }
    public init(dictionaryLiteral elements: (String, JSONValue)...) { self = .object(Dictionary(elements) { $1 }) }
}
