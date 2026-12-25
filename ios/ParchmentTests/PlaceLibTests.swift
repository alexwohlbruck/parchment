import CoreGraphics
import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's `lib/place` tests, run against the ports.
struct AddressLinesTests {
    private let structured = Address(street1: "1 Main St", locality: "Springfield", region: "IL", postalCode: "62701")
    private let formattedOnly = Address(formatted: "1 Main St, Springfield, IL")

    @Test func structuredAddress() {
        #expect(AddressLines.display(structured) == "1 Main St")
        #expect(AddressLines.secondary(structured) == "Springfield, IL 62701")
        #expect(AddressLines.secondary(Address(street1: "x", locality: "Springfield")) == "Springfield")
    }

    @Test func formattedOnlyAddress() {
        #expect(AddressLines.display(formattedOnly) == formattedOnly.formatted)
        #expect(AddressLines.secondary(formattedOnly) == "")
    }

    @Test func fullAddress() {
        #expect(AddressLines.full(structured) == "1 Main St, Springfield, IL, 62701")
        var given = structured
        given.formatted = "as given"
        #expect(AddressLines.full(given) == "as given")
    }

    @Test func rowsPromoteTheCityWithoutAStreet() {
        #expect(AddressLines.rows(structured) == ("1 Main St", "Springfield, IL 62701"))
        #expect(AddressLines.rows(Address(locality: "Charlotte", region: "NC")) == ("Charlotte, NC", ""))
        #expect(AddressLines.rows(formattedOnly) == ("1 Main St, Springfield, IL", ""))
    }

    @Test func noAddress() {
        #expect(AddressLines.display(nil) == "")
        #expect(AddressLines.secondary(nil) == "")
        #expect(AddressLines.full(nil) == "")
    }
}

struct PlaceDetailsTests {
    private func access(_ tags: [String: String]) -> String? { PlaceDetails.wifi(tags)?.labelKey }

    @Test func noWifi() {
        #expect(PlaceDetails.wifi([:]) == nil)
        #expect(PlaceDetails.wifi(["internet_access": "no"]) == nil)
    }

    @Test func wifiByAccessAndFee() {
        #expect(access(["internet_access": "wlan"]) == "place.details.wifi.available")
        #expect(access(["internet_access": "free"]) == "place.details.wifi.free")
        #expect(access(["internet_access": "wlan", "internet_access:fee": "no"]) == "place.details.wifi.free")
        #expect(access(["internet_access": "customers"]) == "place.details.wifi.customers")
        #expect(access(["internet_access": "wlan", "internet_access:fee": "yes"]) == "place.details.wifi.paid")
    }

    @Test func wifiNetworkAndPassword() {
        let wifi = PlaceDetails.wifi(["internet_access": "wlan", "internet_access:ssid": "Cafe", "internet_access:password": "beans"])
        #expect(wifi?.ssid == "Cafe")
        #expect(wifi?.password == "beans")
    }

    @Test func everyWifiLabelIsTranslated() {
        for access in ["available", "free", "customers", "paid"] {
            let key = "place.details.wifi." + access
            #expect(String(localized: String.LocalizationValue(key)) != key)
        }
    }

    @Test func cuisines() {
        #expect(PlaceDetails.cuisines("coffee_shop;italian") == ["Coffee shop", "Italian"])
        #expect(PlaceDetails.cuisines(" thai ") == ["Thai"])
        #expect(PlaceDetails.cuisines(nil) == nil)
        #expect(PlaceDetails.cuisines("") == nil)
    }

    @Test func websitesPreferTheFullList() {
        var place = Place(id: "x")
        #expect(PlaceDetails.websites(place).isEmpty)
        place.contactInfo = ContactInfo(website: AttributedValue(value: "https://a.example", sourceId: "osm"))
        #expect(PlaceDetails.websites(place) == ["https://a.example"])
        place.contactInfo?.websites = AttributedValue(value: ["https://a.example", "https://a.example/menu"], sourceId: "osm")
        #expect(PlaceDetails.websites(place) == ["https://a.example", "https://a.example/menu"])
    }
}

struct PlaceRouteTests {
    @Test func osmIdsSplitTheirType() {
        #expect(PlaceRoute.route(externalIds: ["osm": "node/123"]) == .place(type: "node", id: "123"))
        #expect(PlaceRoute.route(externalIds: ["osm": "way/456"]) == .place(type: "way", id: "456"))
        #expect(PlaceRoute.route(externalIds: ["osm": "relation/789"]) == .place(type: "relation", id: "789"))
    }

    @Test func prefersOsmThenCoordinates() {
        #expect(PlaceRoute.route(externalIds: ["google": "abc", "osm": "node/123"]) == .place(type: "node", id: "123"))
        #expect(PlaceRoute.route(externalIds: ["coords": "35.2271/-80.8431"]) == .placeCoords(lat: 35.2271, lng: -80.8431))
    }

    @Test func geocoderAddressesKeepTheWholeGid() {
        #expect(PlaceRoute.route(externalIds: ["pelias": "openaddresses:address:us/nc/mecklenburg:9944f712"])
            == .placeProvider(provider: "pelias", placeId: "openaddresses:address:us/nc/mecklenburg:9944f712"))
    }

    @Test func nothingToRouteTo() {
        #expect(PlaceRoute.route(externalIds: [:]) == nil)
        #expect(PlaceRoute.route(externalIds: nil) == nil)
    }

    @Test func transitLines() {
        #expect(PlaceRoute.route(for: "transit-route/5:7") == .transitRoute(feedId: "5", routeId: "7"))
        #expect(PlaceRoute.route(for: "transit-route/mta:A:express") == .transitRoute(feedId: "mta", routeId: "A:express"))
        #expect(PlaceRoute.route(for: "osm/node/123") == .place(type: "node", id: "123"))
    }

    @Test func providersAndFallbacks() {
        #expect(PlaceRoute.route(for: "location/Cafe/35.5/-80") == .placeLocation(name: "Cafe", lat: 35.5, lng: -80))
        #expect(PlaceRoute.route(for: "foursquare/a/b") == .placeProvider(provider: "foursquare", placeId: "a/b"))
        #expect(PlaceRoute.route(for: "ChIJabc") == .placeProvider(provider: "google", placeId: "ChIJabc"))
    }

    @Test func waypoints() {
        #expect(PlaceRoute.route(waypointPlaceId: "osm/way/42", location: Coordinates(lat: 1, lng: 2)) == .place(type: "way", id: "42"))
        #expect(PlaceRoute.route(waypointPlaceId: nil, location: Coordinates(lat: 40.7, lng: -74)) == .placeCoords(lat: 40.7, lng: -74))
        #expect(PlaceRoute.route(waypointPlaceId: nil, location: nil) == nil)
    }
}

struct PoiPlaceTests {
    private let point = Coordinates(lat: 40.75, lng: -73.99)
    private let now = "2026-03-02T15:00:00.000Z"

    @Test func identifiesThePlaceByItsElement() {
        let place = PoiPlace.partial(TappedPoi(type: .node, osmId: "42", name: "Joe Coffee"), at: point, timestamp: now)
        #expect(place.id == "osm/node/42")
        #expect(place.externalIds == ["osm": "node/42"])
        #expect(place.name == AttributedValue(value: "Joe Coffee", sourceId: "osm", timestamp: now))
        #expect(place.geometry?.value == PlaceGeometry(type: .point, center: point))
        #expect(place.placeType?.value == "poi")
    }

    @Test func leavesAnUnnamedFeatureUnnamed() {
        #expect(PoiPlace.partial(TappedPoi(type: .way, osmId: "7"), at: point, timestamp: now).name == nil)
    }

    @Test(arguments: [
        (NSNumber(value: 421), OsmElementType.node, "42"),
        (NSNumber(value: 72), .way, "7"),
        (NSNumber(value: 123_453), .relation, "12345"),
    ])
    func decodesPlanetilerIds(id: NSNumber, type: OsmElementType, osmId: String) {
        let parsed = OsmFeatureId.parse(id)
        #expect(parsed?.type == type)
        #expect(parsed?.osmId == osmId)
    }

    @Test func rejectsOtherIds() {
        #expect(OsmFeatureId.parse(NSNumber(value: 424)) == nil)
        #expect(OsmFeatureId.parse(NSNumber(value: 0)) == nil)
        #expect(OsmFeatureId.parse(NSNumber(value: -11)) == nil)
        #expect(OsmFeatureId.parse("abc") == nil)
        #expect(OsmFeatureId.parse(nil) == nil)
        #expect(OsmFeatureId.parse("421")?.osmId == "42")
    }
}

struct PlaceGeometryGeoJSONTests {
    private let square = [Coordinates(lat: 0, lng: 0), Coordinates(lat: 0, lng: 1), Coordinates(lat: 1, lng: 1)]
    private let closed: [[Double]] = [[0, 0], [1, 0], [1, 1], [0, 0]]

    private func place(_ geometry: PlaceGeometry) -> Place {
        var place = Place(id: "osm/way/1")
        place.name = AttributedValue(value: "Park", sourceId: "osm")
        place.placeType = AttributedValue(value: "Park", sourceId: "osm")
        place.geometry = AttributedValue(value: geometry, sourceId: "osm")
        return place
    }

    @Test func closesRings() {
        #expect(PlaceGeometryGeoJSON.closeRing([[0, 0], [1, 0], [1, 1]]) == closed)
        #expect(PlaceGeometryGeoJSON.closeRing([[0, 0], [1, 0], [0, 0]]).count == 3)
        #expect(PlaceGeometryGeoJSON.closeRing([[0, 0]]) == [[0, 0]])
    }

    @Test func nothingForAPointOrNoGeometry() {
        #expect(PlaceGeometryGeoJSON.feature(place(PlaceGeometry(type: .point, center: square[0]))) == nil)
        #expect(PlaceGeometryGeoJSON.feature(Place(id: "x")) == nil)
    }

    @Test func lineFromNodes() {
        let feature = PlaceGeometryGeoJSON.feature(place(PlaceGeometry(type: .linestring, center: square[0], nodes: square)))
        #expect(feature?.shape == .lineString([[0, 0], [1, 0], [1, 1]]))
        #expect(feature?.id == "osm/way/1")
        #expect(feature?.name == "Park")
        #expect(feature?.geometryType == "linestring")
    }

    @Test func polygonPrefersRings() {
        let fromRings = PlaceGeometryGeoJSON.feature(place(PlaceGeometry(type: .polygon, center: square[0], nodes: [], rings: [square])))
        let fromNodes = PlaceGeometryGeoJSON.feature(place(PlaceGeometry(type: .polygon, center: square[0], nodes: square)))
        #expect(fromRings?.shape == .polygon([closed]))
        #expect(fromNodes?.shape == .polygon([closed]))
    }

    @Test func multipolygonInBothForms() throws {
        let ringed = PlaceGeometryGeoJSON.feature(place(PlaceGeometry(type: .multipolygon, center: square[0], polygons: [[square]])))
        #expect(ringed?.shape == .multiPolygon([[closed]]))
        let json = #"{"type":"multipolygon","center":{"lat":0,"lng":0},"polygons":[[{"lat":0,"lng":0},{"lat":0,"lng":1},{"lat":1,"lng":1}]]}"#
        let flat = try JSONDecoder().decode(PlaceGeometry.self, from: Data(json.utf8))
        #expect(PlaceGeometryGeoJSON.feature(place(flat))?.shape == .multiPolygon([[closed]]))
    }
}

struct PlaceCacheTests {
    private final class Clock {
        var now = Date(timeIntervalSince1970: 0)
    }

    private func place(_ id: String) -> Place { Place(id: id) }

    @Test func servesByKeyOrById() {
        let cache = PlaceCache()
        cache.set("id=1", place("osm/node/1"))
        #expect(cache.get("id=1")?.place.id == "osm/node/1")
        #expect(cache.get("lat=1&lng=2", placeId: "osm/node/1")?.place.id == "osm/node/1")
        #expect(cache.get("lat=1&lng=2") == nil)
    }

    @Test func goesStaleAfterTenMinutes() throws {
        let clock = Clock()
        let cache = PlaceCache { clock.now }
        cache.set("id=1", place("a"))
        let entry = try #require(cache.get("id=1"))
        #expect(!cache.isStale(entry))
        clock.now += 10 * 60 + 1
        #expect(cache.isStale(entry))
    }

    @Test func dropsTheLeastRecentlySetPastFifty() {
        let cache = PlaceCache()
        for i in 0..<50 { cache.set("k\(i)", place("p\(i)")) }
        cache.set("k0", place("p0"))
        cache.set("k50", place("p50"))
        #expect(cache.get("k1") == nil)
        #expect(cache.get("other", placeId: "p1") == nil)
        #expect(cache.get("k0")?.place.id == "p0")
        #expect(cache.get("k50")?.place.id == "p50")
    }

    @Test func keysIgnoreParameterOrder() {
        #expect(PlaceCache.key(["b": "2", "a": "1"]) == "a=1&b=2")
    }
}

struct MapPaddingTests {
    @Test func measuresTheGuttersPlusAMargin() {
        // 960 × 800: 5 % of 960 is 48 at the sides, 8 % of 800 is 64 top and bottom.
        let padding = MapPadding.fit(visible: CGRect(x: 400, y: 0, width: 560, height: 800), width: 960, height: 800)
        #expect(padding == MapPadding.Insets(top: 64, right: 48, bottom: 64, left: 448))
    }

    @Test func neverReturnsANegativeGutter() {
        let padding = MapPadding.fit(visible: CGRect(x: -20, y: -10, width: 1000, height: 900), width: 960, height: 800)
        #expect(padding.left == 48)
        #expect(padding.top == 64)
    }

    @Test func clampsTheMargin() {
        let small = MapPadding.fit(visible: CGRect(x: 0, y: 0, width: 200, height: 100), width: 200, height: 100)
        #expect(small.left == 16 && small.top == 16)
        let large = MapPadding.fit(visible: CGRect(x: 0, y: 0, width: 4000, height: 3000), width: 4000, height: 3000)
        #expect(large.left == 100 && large.top == 100)
    }
}

struct FitCameraTests {
    private let none = MapPadding.Insets(top: 0, right: 0, bottom: 0, left: 0)

    @Test func fitsBoundsAndCentresThem() {
        // One degree of longitude at the equator is 512 × 2^z / 360 points wide.
        let bounds = PlaceGeometry.Bounds(minLat: -0.5, minLng: -0.5, maxLat: 0.5, maxLng: 0.5)
        let target = FitCamera.fit(bounds, viewport: CGSize(width: 400, height: 400), padding: none, contentInset: none, maxZoom: 19)
        #expect(abs(target.zoom - log2(400 * 360 / 512)) < 0.01)
        #expect(abs(target.center.lat) < 1e-9 && abs(target.center.lng) < 1e-9)
    }

    @Test func capsTheZoom() {
        let bounds = PlaceGeometry.Bounds(minLat: 35, minLng: -80, maxLat: 35.00001, maxLng: -79.99999)
        let target = FitCamera.fit(bounds, viewport: CGSize(width: 400, height: 800), padding: none, contentInset: none, maxZoom: 19)
        #expect(target.zoom == 19)
    }

    @Test func movesTheCameraSoThePointLandsAtTheFocus() {
        // A focus 100 points above the engine's centre puts the camera 100 points south of the point.
        let target = FitCamera.center(Coordinates(lat: 0, lng: 0), at: CGPoint(x: 200, y: 300), zoom: 10,
                                      viewport: CGSize(width: 400, height: 800), contentInset: none)
        let (_, y) = FitCamera.mercator(target.center)
        #expect(abs((y - 0.5) * 512 * pow(2, 10) - 100) < 0.001)
    }
}

struct OpenLocationCodeTests {
    private static let vectors: [(lat: Double, lng: Double, latInt: Int64, lngInt: Int64, length: Int, code: String)] = {
        let file = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appending(path: "Fixtures/olc-encoding.csv")
        let text = (try? String(contentsOf: file, encoding: .utf8)) ?? ""
        return text.split(separator: "\n").compactMap { line in
            guard !line.hasPrefix("#") else { return nil }
            let f = line.split(separator: ",", omittingEmptySubsequences: false).map(String.init)
            guard f.count == 6, !f[5].isEmpty, let lat = Double(f[0]), let lng = Double(f[1]),
                  let latInt = Int64(f[2]), let lngInt = Int64(f[3]), let length = Int(f[4])
            else { return nil }
            return (lat, lng, latInt, lngInt, length, f[5])
        }
    }()

    @Test func readsTheReferenceVectors() {
        #expect(Self.vectors.count > 100)
    }

    @Test func encodesEveryReferenceVectorFromItsIntegers() {
        for v in Self.vectors {
            #expect(OpenLocationCode.encode(latInt: v.latInt, lngInt: v.lngInt, length: v.length) == v.code, "\(v.lat),\(v.lng)")
        }
    }

    @Test func encodesTheLengthTenVectorsFromDegrees() {
        let tens = Self.vectors.filter { $0.length == 10 }
        #expect(!tens.isEmpty)
        for v in tens {
            #expect(OpenLocationCode.encode(latitude: v.lat, longitude: v.lng) == v.code, "\(v.lat),\(v.lng)")
        }
    }
}

struct PlaceServiceTests {
    @Test func coordinateRoutesSeedTheirOwnPoint() throws {
        let id = try #require(PlaceService.seedId(.placeCoords(lat: 35.2271, lng: -80.8431)))
        #expect(id == "coords/35.2271/-80.8431")
        let seed = try #require(PlaceService.coordinateSeed(id))
        #expect(seed.name?.value == "35.2271, -80.8431")
        #expect(seed.placeType?.value == "Coordinates")
        #expect(seed.geometry?.value.center == Coordinates(lat: 35.2271, lng: -80.8431))
    }

    @Test func requestsByRoute() {
        #expect(PlaceService.requestParams(.place(type: "node", id: "1")) == ["source": "osm", "id": "node/1"])
        #expect(PlaceService.requestParams(.placeProvider(provider: "pelias", placeId: "a/b")) == ["source": "pelias", "id": "a/b"])
        #expect(PlaceService.requestParams(.placeLocation(name: "Cafe", lat: 1.5, lng: 2)) == ["name": "Cafe", "lat": "1.5", "lng": "2.0"])
        #expect(PlaceService.requestParams(.placeCoords(lat: 1.5, lng: 2)) == ["lat": "1.5", "lng": "2.0"])
        #expect(PlaceService.requestParams(.map) == nil)
    }

    @Test func decodesAPlaceLeniently() throws {
        let json = #"{"id":"osm/node/1","name":{"value":"Cafe","sourceId":"osm"},"photos":[{"value":{"url":"u","sourceId":"x"},"sourceId":"x"},{"bad":1}],"amenities":{"cuisine":{"value":"thai","sourceId":"osm"},"broken":3},"geometry":"nonsense","widgets":[{"type":"osm_tags"}]}"#
        let place = try JSONDecoder().decode(Place.self, from: Data(json.utf8))
        #expect(place.name?.value == "Cafe")
        #expect(place.photos.count == 1)
        #expect(place.amenities["cuisine"]?.value == .string("thai"))
        #expect(place.geometry == nil)
        #expect(place.widgets != nil)
    }
}

struct WikimediaPhotoSizeTests {
    @Test func resizesACommonsOriginal() {
        let original = "https://upload.wikimedia.org/wikipedia/commons/b/b9/Aerial_view.jpg?utm_content=original"
        #expect(PlaceDetails.sizedWikimediaURL(original) == "https://commons.wikimedia.org/wiki/Special:FilePath/Aerial_view.jpg?width=1280")
    }

    @Test func leavesThumbnailsAndOtherHostsAlone() {
        let thumb = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b9/A.jpg/960px-A.jpg"
        let other = "https://images.test/wikipedia/commons/b/b9/A.jpg"
        #expect(PlaceDetails.sizedWikimediaURL(thumb) == thumb)
        #expect(PlaceDetails.sizedWikimediaURL(other) == other)
    }
}
