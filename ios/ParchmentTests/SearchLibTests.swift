@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's `lib/search`, `chip-rows`, `map-bounds` and search store tests, run against the ports.
struct SearchResultsRouteTests {
    @Test func categoryLeavesOutWhatTheCallerDidNotKnow() {
        let route = SearchResults.route(categoryId: "group/restrooms", categoryName: "Restrooms", categoryIconCategory: nil)
        #expect(route == .searchResults(SearchQuery(categoryId: "group/restrooms", categoryName: "Restrooms")))
        #expect(SearchResults.route(query: "", categoryId: "amenity/cafe", categoryName: "")
            == .searchResults(SearchQuery(categoryId: "amenity/cafe")))
    }

    @Test func brand() {
        #expect(SearchResults.brandRoute(brandKey: "Q37158", brandName: "Starbucks")
            == .searchResults(SearchQuery(brandKey: "Q37158", brandName: "Starbucks")))
        #expect(SearchResults.brandRoute(brandKey: "name:Joe's") == .searchResults(SearchQuery(brandKey: "name:Joe's")))
    }
}

struct SearchResultDisplayTests {
    private func place(_ id: String = "osm/node/1", name: String? = nil, type: String? = nil, address: String? = nil,
                       bookmark: JSONValue? = nil, icon: PlaceIcon? = nil) -> Place {
        var place = Place(id: id)
        place.name = name.map { AttributedValue(value: $0, sourceId: "") }
        place.placeType = type.map { AttributedValue(value: $0, sourceId: "") }
        place.address = address.map { AttributedValue(value: Address(street1: $0, locality: "Oakland"), sourceId: "") }
        place.bookmark = bookmark
        place.icon = icon
        return place
    }

    @Test func currentLocation() {
        let current = place(SearchResults.currentLocationId)
        #expect(SearchResults.name(current) == "Current location")
        #expect(SearchResults.name(place(SearchResults.currentLocationId, name: "Here")) == "Here")
        #expect(SearchResults.iconName(current) == "Locate")
        #expect(SearchResults.iconPack(current) == .lucide)
    }

    @Test func bookmarkUsesItsOwnNameAndIcon() {
        let saved = place(name: "Joe's Cafe", type: "bookmark", bookmark: .object(["name": .string("Coffee spot"), "icon": .string("HeartIcon")]),
                          icon: PlaceIcon(category: "food_and_drink", icon: "cafe", iconPack: "maki"))
        #expect(SearchResults.name(saved) == "Coffee spot")
        #expect(SearchResults.iconName(saved) == "Heart")
        #expect(SearchResults.iconPack(saved) == .lucide)
        #expect(SearchResults.category(saved) == "food_and_drink")
    }

    @Test func unnamedFallsBackToTypeThenAddress() {
        #expect(SearchResults.name(place(name: "Joe's")) == "Joe's")
        #expect(SearchResults.name(place(type: "drinking water", address: "1 Main St")) == "Drinking water")
        #expect(SearchResults.name(place(type: "Point", address: "300 Webster St")) == "300 Webster St, Oakland")
        for generic in ["place", "poi", "LineString", "Polygon", "MultiPolygon", "Line", "Area"] {
            #expect(SearchResults.name(place(type: generic, address: "1 Main St")) == "1 Main St, Oakland")
        }
    }

    @Test func iconFromPreset() {
        let cafe = place(icon: PlaceIcon(category: "food_and_drink", icon: "cafe", iconPack: "maki"))
        #expect(SearchResults.iconName(cafe) == "cafe")
        #expect(SearchResults.iconPack(cafe) == .maki)
        #expect(SearchResults.iconName(place()) == "MapPin")
        #expect(SearchResults.iconPack(place()) == .lucide)
        #expect(SearchResults.category(place()) == "default")
    }

    @Test func autocompleteToPlace() {
        let result = AutocompleteResult(id: "osm/node/1", type: .place, title: "Joe's", description: "1 Main St", icon: "cafe",
                                        iconPack: "maki", iconCategory: "food_and_drink", lat: 35.2, lng: -80.8)
        let place = SearchResults.place(from: result)
        #expect(place.id == "osm/node/1")
        #expect(place.name?.value == "Joe's")
        #expect(place.address?.value.formatted == "1 Main St")
        #expect(place.placeType?.value == "place")
        #expect(place.geometry?.value == PlaceGeometry(type: .point, center: Coordinates(lat: 35.2, lng: -80.8)))
        #expect(place.icon == PlaceIcon(category: "food_and_drink", icon: "cafe", iconPack: "maki"))
    }

    @Test func autocompleteToPlaceDefaultsAndKinds() {
        let bare = SearchResults.place(from: AutocompleteResult(id: "x", type: .place, title: "X", icon: "Store"))
        #expect(bare.icon == PlaceIcon(category: "default", icon: "Store", iconPack: "lucide"))
        #expect(bare.geometry == nil)
        #expect(bare.address == nil)

        let stop = SearchResults.place(from: AutocompleteResult(id: "gtfs/stop", type: .transitStop, title: "CTC", lat: 1, lng: 2))
        #expect(stop.placeType?.value == "transit_stop")

        let current = SearchResults.place(from: AutocompleteResult(id: "ignored", type: .currentLocation, title: "Here", description: "x"))
        #expect(current.id == SearchResults.currentLocationId)
        #expect(current.address == nil)

        let saved = SearchResults.place(from: AutocompleteResult(id: "b1", type: .bookmark, title: "Home"))
        #expect(SearchResults.name(saved) == "Home")
        #expect(saved.bookmark?["icon"]?.stringValue == "map-pin")
    }
}

struct SearchMatchTests {
    private func result(_ id: String, _ type: SearchResultType, title: String = "", iconCategory: String? = nil,
                        metadata: SearchResultMetadata? = nil) -> SearchResult {
        SearchResult(id: id, type: type, title: title, iconCategory: iconCategory, metadata: metadata ?? SearchResultMetadata(place: Place(id: id)))
    }

    @Test func browsesTheCategoryAQueryNames() {
        let destination = SearchMatch.destination(
            results: [result("amenity/cafe", .category, title: "Cafe", iconCategory: "food_and_drink")], match: "amenity/cafe", intent: nil
        )
        #expect(destination?.route == .searchResults(SearchQuery(
            categoryId: "amenity/cafe", categoryName: "Cafe", categoryIconCategory: "food_and_drink"
        )))
        #expect(destination?.seed == nil)
        #expect(destination?.replacesResults == true)
    }

    @Test func browsesAFilteredCategoryAheadOfAnyMatch() {
        let intent = QueryIntent(intent: .browse, category: .init(id: "amenity/cafe", name: "Cafe"), openNow: true)
        let destination = SearchMatch.destination(results: [result("node/1", .place)], match: "node/1", intent: intent)
        #expect(destination?.route == .searchResults(SearchQuery(categoryId: "amenity/cafe", categoryName: "Cafe")))
        #expect(destination?.browse == intent)
    }

    @Test func listsEveryLocationOfABrand() {
        let brand = result("Q37158", .brand, title: "Starbucks",
                           metadata: SearchResultMetadata(brand: BrandSearchMeta(brandKey: "Q37158", name: "Starbucks")))
        #expect(SearchMatch.destination(results: [brand], match: "Q37158", intent: nil)?.route
            == .searchResults(SearchQuery(brandKey: "Q37158", brandName: "Starbucks")))
    }

    @Test func opensAPlace() {
        let destination = SearchMatch.destination(results: [result("osm/node/1", .place)], match: "osm/node/1", intent: nil)
        #expect(destination?.route == .place(type: "node", id: "1"))
        #expect(destination?.seed?.id == "osm/node/1")
        #expect(destination?.replacesResults == false)
    }

    @Test func opensAGtfsOnlyStopAtItsCoordinates() {
        var stop = Place(id: "gtfs/stop")
        stop.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: Coordinates(lat: 35.2, lng: -80.8)), sourceId: "")
        let destination = SearchMatch.destination(
            results: [result("gtfs/stop", .transitStop, title: "CTC/Arena", metadata: SearchResultMetadata(place: stop))],
            match: "gtfs/stop", intent: nil
        )
        #expect(destination?.route == .placeLocation(name: "CTC/Arena", lat: 35.2, lng: -80.8))
        #expect(destination?.route.placeQuery?.complex == true)
    }

    @Test func skipsAskWhileAskIsNotOffered() {
        let intent = QueryIntent(intent: .ask, residual: "quiet cafe for a date")
        #expect(SearchMatch.destination(results: [], match: nil, intent: intent) == nil)
    }

    @Test func listsResultsWithoutAMatch() {
        #expect(SearchMatch.destination(results: [result("node/1", .place)], match: nil, intent: nil) == nil)
        #expect(SearchMatch.destination(results: [], match: "gone", intent: nil) == nil)
    }

    @Test func transitStopRouteNamesAnUnnamedStation() {
        #expect(PlaceRoute.transitStopRoute(name: "", lat: 1, lng: 2) == .placeLocation(name: "Station", lat: 1, lng: 2))
    }
}

struct ChipRowsTests {
    @Test func keepsOneOrTwoChipsOnASingleRow() {
        #expect(ChipRows.rows([Int]()) == [[]])
        #expect(ChipRows.rows([1, 2]) == [[1, 2]])
    }

    @Test func dealsMoreThanTwoAlternatelyAcrossTwoRows() {
        #expect(ChipRows.rows([1, 2, 3, 4, 5]) == [[1, 3, 5], [2, 4]])
    }
}

struct MapBoundsMathTests {
    @Test func boxesEveryPoint() {
        let points = [Coordinates(lat: 35, lng: -80), Coordinates(lat: 36, lng: -81), Coordinates(lat: 35.5, lng: -79)]
        #expect(MapBoundsMath.boundsOfPoints(points) == MapBounds(north: 36, south: 35, east: -79, west: -81))
    }

    @Test func ignoresPointsWithoutCoordinates() {
        let points = [Coordinates(lat: 35, lng: -80), Coordinates(lat: .nan, lng: 0)]
        #expect(MapBoundsMath.boundsOfPoints(points) == MapBounds(north: 35, south: 35, east: -80, west: -80))
    }

    @Test func nothingToBox() {
        #expect(MapBoundsMath.boundsOfPoints([Coordinates]()) == nil)
    }

    @Test func aroundIsWiderInLongitudeAwayFromTheEquator() {
        let atEquator = MapBoundsMath.boundsAround(Coordinates(lat: 0, lng: 10), radiusKm: 5)
        #expect(abs(atEquator.north - 5 / 111) < 1e-9)
        #expect(abs(atEquator.south + 5 / 111) < 1e-9)
        #expect(abs(atEquator.east - 10 - 5 / 111) < 1e-9)

        let at60 = MapBoundsMath.boundsAround(Coordinates(lat: 60, lng: 10), radiusKm: 5)
        #expect(abs(at60.east - 10 - 5 / 111 * 2) < 1e-9)
        #expect(abs(at60.north - 60 - 5 / 111) < 1e-9)
    }

    @Test func containsTheEdgesAndExcludesWhatIsOutside() {
        let bounds = MapBounds(north: 2, south: 0, east: 2, west: 0)
        #expect(MapBoundsMath.contains(bounds, Coordinates(lat: 1, lng: 1)))
        #expect(MapBoundsMath.contains(bounds, Coordinates(lat: 2, lng: 0)))
        #expect(!MapBoundsMath.contains(bounds, Coordinates(lat: 2.1, lng: 1)))
        #expect(!MapBoundsMath.contains(bounds, Coordinates(lat: 1, lng: -0.1)))
    }

    @Test func newViewFraction() {
        let view = MapBounds(north: 2, south: 0, east: 2, west: 0)
        #expect(MapBoundsMath.newViewFraction(previous: view, current: view) == 0)
        #expect(MapBoundsMath.newViewFraction(previous: view, current: MapBounds(north: 2, south: 0, east: 3, west: 1)) == 0.5)
        #expect(MapBoundsMath.newViewFraction(previous: view, current: MapBounds(north: 6, south: 4, east: 2, west: 0)) == 1)
        #expect(MapBoundsMath.newViewFraction(previous: view, current: MapBounds(north: 1, south: 1, east: 1, west: 1)) == 0)
    }
}

struct CommonCategoriesTests {
    @Test func listsTheWebsShortcutsInOrder() {
        #expect(CommonCategories.all.count == 71)
        #expect(CommonCategories.all.prefix(2).map(\.id) == ["amenity/restaurant", "group/coffee_shop"])
        #expect(Set(CommonCategories.all.map(\.id)).count == 71)
        #expect(CommonCategories.category(id: "group/coffee_shop")
            == CommonCategory("group/coffee_shop", "coffee", icon: "Coffee", category: "food_and_drink"))
        #expect(CommonCategories.all.last?.labelKey == "palette.commands.search.commonCategories.beaches")
    }
}

struct SearchSuggestionsTests {
    private let cafe = AutocompleteResult(id: "osm/node/1", type: .place, title: "Joe's", description: "1 Main St")
    private let cafes = AutocompleteResult(id: "amenity/cafe", type: .category, title: "Cafe")
    private let starbucks = AutocompleteResult(id: "Q37158", type: .brand, title: "Starbucks",
                                               brand: BrandSearchMeta(brandKey: "Q37158", name: "Starbucks", locationCount: 12))

    private func kinds(_ groups: [SearchSuggestions.Group]) -> [SearchSuggestions.Kind] { groups.map(\.kind) }

    @Test func emptyQueryShowsEveryCommonCategoryAsChips() {
        let groups = SearchSuggestions.empty()
        #expect(kinds(groups) == [.suggestedCategories])
        #expect(groups[0].items.count == 71)
        #expect(groups[0].items.first == .common(CommonCategories.all[0]))
        #expect(groups[0].kind.isChips)
        #expect(groups[0].kind.headingKey == "palette.commands.search.groups.suggestedCategories")
    }

    @Test func groupsInPaletteOrderKeepingServerOrder() {
        let stop = AutocompleteResult(id: "gtfs/s", type: .transitStop, title: "CTC")
        let line = AutocompleteResult(id: "transit-route/f:r", type: .transitRoute, title: "Blue")
        let groups = SearchSuggestions.typed([stop, cafes, cafe, starbucks, line])
        #expect(kinds(groups) == [.brands, .categories, .places])
        #expect(groups[2].items == [.result(stop), .result(cafe), .result(line)])
    }

    @Test func onlyNonEmptyGroups() {
        #expect(kinds(SearchSuggestions.typed([cafe])) == [.places])
        #expect(SearchSuggestions.typed([]).isEmpty)
    }

    @Test func skipsCurrentLocationAndBrandsWithoutABrand() {
        let results = [
            AutocompleteResult(id: "here", type: .currentLocation, title: "Here"),
            AutocompleteResult(id: "Q1", type: .brand, title: "Nameless"),
        ]
        #expect(SearchSuggestions.typed(results).isEmpty)
    }

    @Test func listsABookmarkAsThePlaceItSavesAndDropsThePlainHit() {
        let results = [
            AutocompleteResult(id: "osm/node/1", type: .place, title: "Cafe"),
            AutocompleteResult(id: "b1", type: .bookmark, title: "Cafe"),
            AutocompleteResult(id: "osm/node/2", type: .place, title: "Other"),
        ]
        let groups = SearchSuggestions.typed(results) { $0 == "b1" ? "osm/node/1" : nil }
        #expect(groups.map(\.kind) == [.places])
        #expect(groups.first?.items == [.result(results[1]), .result(results[2])])
    }

    @Test func showsFrequentsAsTilesBeforeTheCategoryChips() {
        let home = Bookmark(json: try! JSONValue(text: #"{"id":"h","externalIds":{"osm":"node/5"},"frequentType":"home"}"#))!
        let plain = Bookmark(json: try! JSONValue(text: #"{"id":"p","externalIds":{"osm":"node/6"}}"#))!
        #expect(SearchSuggestions.empty(frequents: [home, plain]).map(\.kind) == [.frequents, .suggestedCategories])
        #expect(SearchSuggestions.empty().map(\.kind) == [.suggestedCategories])
    }

    @Test func dropsWhatAnotherGroupAlreadyShows() {
        let groups = SearchSuggestions.typed([cafe, cafes, starbucks], excluding: ["place:osm/node/1", "brand:Q37158"])
        #expect(groups == [SearchSuggestions.Group(kind: .categories, items: [.result(cafes)])])
        #expect(SearchSuggestions.identity(of: cafes) == "category:amenity/cafe")
    }

    @Test func secondLineHidesRawTags() {
        #expect(SearchSuggestions.secondLine(cafe) == .text("1 Main St"))
        var tagged = cafe
        tagged.description = "amenity=cafe"
        #expect(SearchSuggestions.secondLine(tagged) == nil)
        var stop = tagged
        stop.type = .transitStop
        #expect(SearchSuggestions.secondLine(stop) == .text("amenity=cafe"))
    }

    @Test func brandSecondLine() {
        #expect(SearchSuggestions.secondLine(starbucks) == .locations(count: 12))
        var unknown = starbucks
        unknown.brand?.locationCount = nil
        #expect(SearchSuggestions.secondLine(unknown) == .seeAllLocations)
    }

    @Test func transitLineReadsByItsLongName() {
        var line = AutocompleteResult(id: "transit-route/f:r", type: .transitRoute, title: "Q")
        #expect(SearchSuggestions.title(line) == "Q")
        line.transitLine = TransitLineRef(feedId: "f", routeId: "r", shortName: "Q", longName: "Broadway Express")
        #expect(SearchSuggestions.title(line) == "Broadway Express")
        #expect(SearchSuggestions.iconName(line) == "TrainFront")
    }

    @Test func icons() {
        #expect(SearchSuggestions.iconName(starbucks) == "Store")
        #expect(SearchSuggestions.iconName(cafe) == "MapPin")
        var colored = cafe
        colored.iconCategory = "food_and_drink"
        #expect(SearchSuggestions.iconCategory(colored) == "food_and_drink")
        colored.type = .transitStop
        #expect(SearchSuggestions.iconCategory(colored) == "default")
    }
}

struct SearchPagingTests {
    @Test func categoryTitleFallsBackToTheId() {
        #expect(SearchPaging.categoryTitle(categoryId: "amenity/fast_food", categoryName: "Burgers", storeName: "Fast food") == "Burgers")
        #expect(SearchPaging.categoryTitle(categoryId: "amenity/fast_food", categoryName: nil, storeName: "Fast food") == "Fast food")
        #expect(SearchPaging.categoryTitle(categoryId: "amenity/fast_food", categoryName: nil, storeName: nil) == "Fast Food")
        #expect(SearchPaging.categoryTitle(categoryId: "restaurant", categoryName: "", storeName: "") == "Restaurant")
        #expect(SearchPaging.categoryTitle(categoryId: nil, categoryName: nil, storeName: nil) == "")
    }

    @Test func appendDropsAlreadyListedIds() {
        let listed = [Place(id: "1"), Place(id: "2")]
        let appended = SearchPaging.append([Place(id: "2"), Place(id: "3")], to: listed)
        #expect(appended.map(\.id) == ["1", "2", "3"])
        #expect(SearchPaging.append([], to: listed).map(\.id) == ["1", "2"])
    }

    @Test func hitMaxResults() {
        #expect(!SearchPaging.hitMaxResults(count: 1, maxResults: nil))
        #expect(SearchPaging.hitMaxResults(count: 2, maxResults: 2))
        #expect(SearchPaging.hitMaxResults(count: 3, maxResults: 2))
        #expect(!SearchPaging.hitMaxResults(count: 1, maxResults: 10))
    }

    @Test func refreshesOnlyAgainstABaseline() {
        let view = MapBounds(north: 2, south: 0, east: 2, west: 0)
        let nudged = MapBounds(north: 2, south: 0, east: 2.2, west: 0.2)
        let panned = MapBounds(north: 2, south: 0, east: 3, west: 1)
        #expect(!SearchPaging.shouldRefresh(baseline: nil, current: panned, hitMaxResults: true))
        #expect(!SearchPaging.shouldRefresh(baseline: view, current: nil, hitMaxResults: true))
        #expect(!SearchPaging.shouldRefresh(baseline: view, current: nudged, hitMaxResults: false))
        #expect(SearchPaging.shouldRefresh(baseline: view, current: nudged, hitMaxResults: true))
        #expect(SearchPaging.shouldRefresh(baseline: view, current: panned, hitMaxResults: false))
    }
}
