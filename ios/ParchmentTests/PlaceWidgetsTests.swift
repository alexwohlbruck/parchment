import CoreGraphics
import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's tests for the place widgets phase (10b), run against the ports.
struct OsmTagDisplayTests {
    private let english = Locale(identifier: "en_US")

    @Test func formatsEachDatePrecision() {
        #expect(OsmTagDisplay.formatDate("1985", locale: english) == "1985")
        #expect(OsmTagDisplay.formatDate("1985-06", locale: english) == "June 1985")
        #expect(OsmTagDisplay.formatDate("1985-06-15", locale: english) == "June 15, 1985")
    }

    @Test func otherDatesAreNil() {
        #expect(OsmTagDisplay.formatDate("~1985", locale: english) == nil)
        #expect(OsmTagDisplay.formatDate("June 1985", locale: english) == nil)
        #expect(OsmTagDisplay.formatDate("1985-13", locale: english) == nil)
    }

    @Test func groupsSubKeysUnderTheirRoot() {
        let groups = OsmTagDisplay.group([("payment", "yes"), ("payment:cash", "yes"), ("payment:cards", "no")])
        #expect(groups == [
            OsmTagDisplay.TagGroup(rootKey: "payment", rootValue: "yes", subtags: [
                .init(subKey: "cash", fullKey: "payment:cash", value: "yes"),
                .init(subKey: "cards", fullKey: "payment:cards", value: "no"),
            ]),
        ])
    }

    @Test func ordersPriorityKeysFirstThenAlphabetically() {
        let groups = OsmTagDisplay.group([("zoo", "x"), ("cuisine", "pizza"), ("atm", "yes"), ("capacity", "10")])
        #expect(groups.map(\.rootKey) == ["capacity", "cuisine", "atm", "zoo"])
    }

    @Test func labels() {
        #expect(OsmTagLabels.label("capacity:disabled") == "Disabled Spaces")
        #expect(OsmTagLabels.label("bicycle_parking") == "Parking Type")
        #expect(OsmTagLabels.label("some_new-key") == "Some New Key")
        #expect(OsmTagLabels.i18nKey("parking:condition") == "parking_condition")
        #expect(OsmTagLabels.i18nKey("toilets:wheelchair-x") == "toilets_wheelchair_x")
    }

    @Test func formatsValues() {
        let format = { (key: String, value: String) in OsmTagRows.format(key: key, value: value, metric: true, locale: english).text }
        #expect(format("cuisine", "italian;wood_fired pizza") == "Italian, Wood Fired Pizza")
        #expect(format("height", "12.4") == "12 m")
        #expect(OsmTagRows.format(key: "height", value: "10 m", metric: false, locale: english).text == "33 ft")
        #expect(format("start_date", "1985-06") == "June 1985")
        #expect(format("maxspeed", "50") == "50 km/h")
        #expect(format("covered", "yes") == "Yes")
        #expect(format("access", "permissive") == "Permissive")
        #expect(format("bicycle_parking", "wall_loops") == "Wall Loops")
        #expect(format("level", "0") == "0")
        #expect(OsmTagRows.format(key: "website", value: "https://example.com", metric: true).link == URL(string: "https://example.com"))
    }

    @Test func numbersFloorsFromTheChosenGroundFloor() {
        let oneBased = { (key: String, value: String) in
            OsmTagRows.format(key: key, value: value, metric: true, floors: .oneBased, locale: english).text
        }
        #expect(oneBased("level", "0") == "1")
        #expect(oneBased("level", "-1") == "0")
        #expect(oneBased("level", "2;3") == "3")
        #expect(oneBased("level", "mezzanine") == "Mezzanine")
        #expect(oneBased("capacity", "0") == "0")
        #expect(FloorNumbering.zeroBased.level("3") == nil)
    }

    @Test func groupLayouts() {
        let rows = OsmTagRows.groups([("capacity", "8"), ("capacity:disabled", "1"), ("survey", "x"), ("MHK:Style", "A"),
                                      ("MHK:Owner", "Private"), ("toilets:wheelchair", "yes")], metric: true)
        #expect(rows.map(\.id) == ["capacity", "toilets", "MHK", "survey"])
        // A root with a value nests its sub-tags under it.
        #expect(rows[0].rows.map(\.label) == ["Capacity", "Disabled spaces"])
        #expect(rows[0].rows.map(\.nested) == [false, true])
        // A lone sub-tag is one row, under its own label when it has one.
        #expect(rows[1].caption == nil && rows[1].rows.map(\.label) == ["Wheelchair restroom"])
        // Several sub-tags and no value: a caption over nested rows.
        #expect(rows[2].caption == "MHK")
        #expect(rows[2].rows.map(\.label) == ["Style", "Owner"])
    }
}

struct PlaceDisplayTests {
    private func place(name: String? = "Blue Bottle Coffee", type: String? = "cafe") -> Place {
        var place = Place(id: "p1")
        place.name = name.map { AttributedValue(value: $0, sourceId: "osm") }
        place.placeType = type.map { AttributedValue(value: $0, sourceId: "osm") }
        place.address = AttributedValue(value: Address(street1: "300 Webster St", locality: "Oakland"), sourceId: "osm")
        return place
    }

    @Test func carriesTheIdentifyingFields() {
        let display = PlaceDisplay(place())
        #expect(display.title == "Blue Bottle Coffee")
        #expect(display.placeType == "Cafe")
        #expect(display.address == "300 Webster St, Oakland")
        #expect(RelatedPlaces.route("osm/node/1") == .place(type: "node", id: "1"))
    }

    @Test func unnamedPoiDropsTheType() {
        let display = PlaceDisplay(place(name: nil))
        #expect(display.title == "Cafe")
        #expect(display.placeType == nil)
    }

    @Test func geometryTypeFallbackIsHidden() {
        #expect(PlaceDisplay(place(type: "Point")).placeType == nil)
    }

    @Test func addressRestatingTheTitleIsHidden() {
        let display = PlaceDisplay(place(name: nil, type: "Point"))
        #expect(display.title == "300 Webster St, Oakland")
        #expect(display.address == nil)
    }

    @Test func scalesTheRating() {
        var rated = place()
        rated.ratings = PlaceRatings(rating: AttributedValue(value: 0.9, sourceId: "x"),
                                     reviewCount: AttributedValue(value: 1240, sourceId: "x"))
        let display = PlaceDisplay(rated)
        #expect(abs((display.rating ?? 0) - 4.5) < 0.0001)
        #expect(display.reviewCount == 1240)
        #expect(PlaceDisplay(place()).rating == nil)
    }

    @Test func evaluatesHoursAgainstThePlaceClock() {
        var always = place()
        always.openingHours = AttributedValue(value: OpeningHours(regularHours: (0...6).map {
            OpeningTime(day: $0, open: "00:00", close: "00:00")
        }), sourceId: "osm")
        #expect(PlaceDisplay(always).openState == .open)
        #expect(PlaceDisplay(always).hoursText == String(localized: "place.hours.open247"))

        var closed = place()
        closed.openingHours = AttributedValue(value: OpeningHours(regularHours: [], isPermanentlyClosed: true), sourceId: "osm")
        #expect(PlaceDisplay(closed).openState == .closed)
        #expect(PlaceDisplay(place()).openState == nil)
    }

    @Test func summaryDropsTheRepeatedCategory() {
        var cafe = place(name: "Starbucks", type: "Coffeehouse")
        cafe.tags = ["amenity": "cafe", "cuisine": "coffee_shop;donut"]
        cafe.summary = "Coffee Shop"
        #expect(PlaceDisplay(cafe).summary == nil)
        cafe.summary = "Coffee Shop · Outdoor seating"
        #expect(PlaceDisplay(cafe).summary == "Outdoor seating")

        var rack = place(name: "Rack", type: "Bicycle Parking")
        rack.summary = "Covered · 6 bicycles"
        #expect(PlaceDisplay(rack).summary == "Covered · 6 bicycles")
    }

    /// `PlaceCard.test.ts`'s density cases, against the row.
    @Test func densities() {
        var rich = place()
        rich.contactInfo = ContactInfo(phone: AttributedValue(value: "+1 510 555 0100", sourceId: "x"))
        rich.ratings = PlaceRatings(rating: AttributedValue(value: 0.9, sourceId: "x"))
        rich.summary = "Outdoor seating · Wi-Fi"
        let display = PlaceDisplay(rich)

        let compact = PlaceRow.Lines(display, density: .compact)
        #expect(compact.primary && !compact.address && !compact.rating && compact.count == 1)

        let standard = PlaceRow.Lines(display, density: .default)
        #expect(standard.typeAndHours && standard.address && !standard.rating && !standard.summary && !standard.phone)

        let full = PlaceRow.Lines(display, density: .rich)
        #expect(full.typeAndHours && full.summary && full.address && full.phone && full.rating && full.count == 4)

        var sparse = place(type: "place")
        sparse.address = nil
        #expect(PlaceRow.Lines(PlaceDisplay(sparse), density: .default).count == 0)
    }
}

struct RelatedPlacesTests {
    @Test func parentToPlace() {
        let icon = PlaceIcon(category: "default", icon: "commercial", iconPack: "maki")
        let place = RelatedPlaces.place(RelatedParent(id: "osm/way/1", name: "Mall", placeType: "Retail Area", icon: icon))
        #expect(place.id == "osm/way/1")
        #expect(place.name?.value == "Mall")
        #expect(place.placeType?.value == "Retail Area")
        #expect(place.icon == icon)
        #expect(RelatedPlaces.place(RelatedParent(id: "x")).name == nil)
    }

    @Test func bareOsmIdsOpenAsOsm() {
        #expect(RelatedPlaces.route("relation/123") == .place(type: "relation", id: "123"))
        #expect(RelatedPlaces.route("osm/way/9") == .place(type: "way", id: "9"))
        #expect(RelatedPlaces.route("foursquare/abc") == .placeProvider(provider: "foursquare", placeId: "abc"))
    }

    @Test func headingCountAndPreview() throws {
        let json = #"{"strategy":"children","children":[{"id":"a"},{"id":"b"},{"id":"c"},{"id":"d"}],"parents":[],"centerLat":0,"centerLng":0,"hasMore":true}"#
        let data = try JSONDecoder().decode(RelatedPlacesData.self, from: Data(json.utf8))
        let info = RelatedPlacesInfo(data: data, placeName: "Mall")
        #expect(info.heading == "Inside Mall")
        #expect(RelatedPlacesInfo(data: data, placeName: nil).heading == "Inside this place")
        #expect(info.countBadge == "4+")
        #expect(info.preview.map(\.id) == ["a", "b", "c"])
        #expect(info.tabId == "related:children")
    }
}

struct WidgetDescriptorsTests {
    private func descriptor(_ json: String) throws -> WidgetDescriptor {
        try JSONDecoder().decode(WidgetDescriptor.self, from: Data(json.utf8))
    }

    @Test func keys() throws {
        let related = try descriptor(#"{"type":"related_places","dataType":"async","title":"","estimatedHeight":110,"params":{"strategy":"children","limit":20,"open":true}}"#)
        #expect(WidgetDescriptors.key(related) == "related_places:children")
        #expect(related.query == ["strategy": "children", "limit": "20", "open": "true"])
        let bikes = try descriptor(#"{"type":"bikeshare","dataType":"async","title":"","estimatedHeight":90,"params":{}}"#)
        #expect(WidgetDescriptors.key(bikes) == "bikeshare")
    }

    @Test func decodesStaticTagsInTheirOrder() throws {
        let staticData = #"{"type":"osm_tags","data":{"value":{"type":"x","zeta":"1","alpha":"say \"hi\"","beta:{a}":"b"},"sourceId":"osm"},"sources":[]}"#
        let escaped = String(data: try JSONEncoder().encode(staticData), encoding: .utf8)!
        let osm = try descriptor(#"{"type":"osm_tags","dataType":"static","title":"","estimatedHeight":0,"params":{"staticData":\#(escaped)}}"#)
        let data = try #require(WidgetDescriptors.staticData(osm))
        let tags = try #require(WidgetDescriptors.osmTags(data))
        #expect(tags.map(\.key) == ["type", "zeta", "alpha", "beta:{a}"])
        #expect(tags[2].value == #"say "hi""#)
        #expect(PlaceWidgetsModel.decode(.osmTags, data) == .osmTags([
            .init(key: "type", value: "x"), .init(key: "zeta", value: "1"),
            .init(key: "alpha", value: #"say "hi""#), .init(key: "beta:{a}", value: "b"),
        ]))
    }

    @Test func asyncDescriptorsHaveNoStaticData() throws {
        let related = try descriptor(#"{"type":"related_places","dataType":"async","title":"","estimatedHeight":0,"params":{"staticData":"{}"}}"#)
        #expect(WidgetDescriptors.staticData(related) == nil)
    }

    @Test func emptyBikeshareHides() {
        let json = #"{"type":"bikeshare","data":{"value":null,"sourceId":"gbfs"},"sources":[]}"#
        #expect(PlaceWidgetsModel.decode(.bikeshare, Data(json.utf8)) == nil)
    }
}

struct EdgeHintTests {
    private let area = CGRect(x: 0, y: 0, width: 400, height: 800)

    @Test func nilInside() {
        #expect(EdgeHint.hint(for: CGPoint(x: 200, y: 400), in: area, inset: 32) == nil)
        #expect(EdgeHint.hint(for: CGPoint(x: 400, y: 800), in: area, inset: 32) == nil)
    }

    @Test func sitsOnTheInsetEdgeFacingThePoint() throws {
        let hint = try #require(EdgeHint.hint(for: CGPoint(x: 1000, y: 400), in: area, inset: 32))
        #expect(hint.point == CGPoint(x: 368, y: 400))
        #expect(hint.angle == 0)
    }

    @Test func followsTheLineFromTheCentre() throws {
        let hint = try #require(EdgeHint.hint(for: CGPoint(x: 0, y: -400), in: area, inset: 32))
        #expect(abs(hint.point.y - 32) < 0.001)
        #expect(abs(hint.point.x - (200 - 368 / 4)) < 0.001)
        #expect(abs(hint.angle - atan2(-800, -200)) < 0.0001)
    }

    @Test func settlesInACorner() throws {
        let hint = try #require(EdgeHint.hint(for: CGPoint(x: 200 + 1680, y: 400 + 3680), in: area, inset: 32))
        #expect(abs(hint.point.x - 368) < 0.001)
        #expect(abs(hint.point.y - 768) < 0.001)
    }

    @Test func staysAboveABottomSheet() throws {
        let hint = try #require(EdgeHint.hint(for: CGPoint(x: 200, y: 600), in: CGRect(x: 0, y: 0, width: 400, height: 300), inset: 32))
        #expect(hint.point == CGPoint(x: 200, y: 268))
    }

    @Test func nilWhenTheAreaIsTooSmall() {
        #expect(EdgeHint.hint(for: CGPoint(x: 500, y: 10), in: CGRect(x: 0, y: 0, width: 400, height: 50), inset: 32) == nil)
    }
}

struct WhatFreeWordsTests {
    /// Published by what3words and WhatFreeWords.
    private static let known: [(String, Double, Double)] = [
        ("filled.count.soap", 51.520847, -0.195521),
        ("index.home.raft", 51.521251, -0.203586),
        ("joyful.nail.harmonica", 37.234328, -115.806657),
    ]

    @Test func matchesPublishedAddressesBothWays() async throws {
        let w3w = try await WhatFreeWordsService.shared.encoder()
        for (words, lat, lng) in Self.known {
            #expect(w3w.coordinates(words) == Coordinates(lat: lat, lng: lng))
            #expect(w3w.words(lat: lat, lng: lng) == words)
        }
    }

    @Test func roundTripsAcrossTheGrid() async throws {
        let w3w = try await WhatFreeWordsService.shared.encoder()
        for i in 0..<2000 {
            let lat = Double((i * 7919) % 17000) / 100 - 85
            let lng = Double((i * 104_729) % 36000) / 100 - 180
            guard let words = w3w.words(lat: lat, lng: lng) else { continue }
            let back = try #require(w3w.coordinates(words))
            #expect(abs(back.lat - lat) < 0.00003)
            #expect(w3w.words(lat: back.lat, lng: back.lng) == words)
        }
    }

    @Test func nilOffTheListAndOffTheGrid() async throws {
        let w3w = try await WhatFreeWordsService.shared.encoder()
        #expect(w3w.coordinates("maps.google.com") == nil)
        #expect(w3w.coordinates("filled.count") == nil)
        #expect(w3w.words(lat: 91, lng: 0) == nil)
        #expect(await WhatFreeWordsService.shared.address(at: Coordinates(lat: 51.520847, lng: -0.195521)) == "///filled.count.soap")
    }
}

struct PlaceQueryTests {
    @Test func parsesTabAndComplex() {
        let route = RouteParser.route(from: "/place/way/1?tab=related:children&complex=1")
        #expect(route == .place(type: "way", id: "1"))
        #expect(route.placeQuery?.tab == "related:children")
        #expect(route.placeQuery?.complex == true)
        #expect(RouteParser.route(from: "/place/coords/1/2").placeQuery?.tab == nil)
    }

    @Test func writesTheQueryBack() {
        let route = AppRoute.place(type: "way", id: "1", query: PlaceQuery(tab: "reviews", complex: true))
        #expect(RouteParser.path(for: route) == "/place/way/1?complex=1&tab=reviews")
        #expect(RouteParser.path(for: route.with(PlaceQuery(tab: "overview"))) == "/place/way/1")
    }

    @Test func aQueryChangeKeepsTheRoute() {
        let router = Router()
        router.push(.place(type: "way", id: "1"))
        router.setQuery(PlaceQuery(tab: "reviews"), for: .place(type: "way", id: "1"))
        #expect(router.contentStack.count == 1)
        #expect(router.route.placeQuery?.tab == "reviews")
    }

    @Test func searchCarriesTheBrand() {
        let route = AppRoute.searchResults(SearchQuery(brandKey: "Q38076", brandName: "McDonald's", lat: "1.5", lng: "2"))
        #expect(RouteParser.path(for: route) == "/search?brandKey=Q38076&brandName=McDonald's&lat=1.5&lng=2")
        #expect(RouteParser.route(from: RouteParser.path(for: route)) == route)
    }

    @Test func brandFromTags() {
        var place = Place(id: "p")
        place.tags = ["brand": "  Blue   Bottle "]
        #expect(BrandSeeAllChip.brand(place)?.brandKey == "name:blue bottle")
        place.tags = ["brand": "Target", "brand:wikidata": "Q1046951"]
        #expect(BrandSeeAllChip.brand(place) == PlaceBrand(brandKey: "Q1046951", name: "Target", wikidata: "Q1046951"))
        place.tags = [:]
        #expect(BrandSeeAllChip.brand(place) == nil)
    }
}
