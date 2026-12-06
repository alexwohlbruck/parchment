import Foundation
import Testing
@testable import Parchment

private let english = Locale(identifier: "en_US")
private let utc = TimeZone(identifier: "UTC")!
private let mon = 1, tue = 2, sat = 6, sun = 0

private func at(_ iso: String) -> Date { try! Date(iso, strategy: .iso8601) }

private func hours(_ slots: [OpeningTime], _ build: (inout OpeningHours) -> Void = { _ in }) -> OpeningHours {
    var hours = OpeningHours(regularHours: slots)
    build(&hours)
    return hours
}

private func place(_ id: String, tags: [String: String] = [:], hours: OpeningHours? = nil, rating: Double? = nil,
                   center: Coordinates? = nil) -> Place {
    var place = Place(id: id)
    place.tags = tags
    place.timezone = "UTC"
    place.openingHours = hours.map { AttributedValue(value: $0, sourceId: "osm") }
    place.ratings = rating.map { PlaceRatings(rating: AttributedValue(value: $0, sourceId: "osm")) }
    place.geometry = center.map { AttributedValue(value: PlaceGeometry(type: .point, center: $0), sourceId: "osm") }
    return place
}

/// `isPlaceOpenAt` and `isPlaceOpenUntil` cases from `place-hours.test.ts`. 2026-08-17 is a Monday.
struct PlaceOpenFilterTests {
    private let cafe = hours([OpeningTime(day: mon, open: "07:00", close: "22:00")])
    private let bar = hours([OpeningTime(day: sat, open: "22:00", close: "02:00")])
    private let split = hours([OpeningTime(day: mon, open: "07:00", close: "14:00"), OpeningTime(day: mon, open: "17:00", close: "23:00")])

    private func openAt(_ hours: OpeningHours?, _ time: String, _ day: Int?, _ iso: String = "2026-08-17T12:00:00Z",
                        zone: String = "UTC") -> Bool? {
        PlaceHours.isOpenAt(hours, time: time, day: day, timezone: zone, now: at(iso), deviceZone: utc)
    }

    private func openUntil(_ hours: OpeningHours?, _ time: String, _ day: Int?, _ iso: String = "2026-08-17T12:00:00Z",
                           zone: String = "UTC") -> Bool? {
        PlaceHours.isOpenUntil(hours, time: time, day: day, timezone: zone, now: at(iso), deviceZone: utc)
    }

    @Test func openNow() {
        #expect(PlaceHours.isOpenNow(bar, timezone: "UTC", now: at("2026-08-22T23:30:00Z")) == true)
        #expect(PlaceHours.isOpenNow(bar, timezone: "UTC", now: at("2026-08-23T02:30:00Z")) == false)
        #expect(PlaceHours.isOpenNow(hours([]), timezone: "UTC") == nil)
        #expect(PlaceHours.isOpenNow(nil, timezone: "UTC") == nil)
    }

    @Test func openAtTheNamedDay() {
        #expect(openAt(cafe, "09:00", mon) == true)
        #expect(openAt(cafe, "06:30", mon) == false)
        #expect(openAt(cafe, "09:00", tue) == false)
    }

    @Test func openAtFindsTheSmallHoursInsideTheNightBefore() {
        #expect(openAt(bar, "01:00", sun) == true)
        #expect(openAt(bar, "01:00", sat) == false)
    }

    @Test func openAtReadsATimeAlreadyPastAsTomorrows() {
        #expect(openAt(cafe, "09:00", nil, "2026-08-16T23:00:00Z") == true)
        #expect(openAt(cafe, "09:00", nil, "2026-08-17T23:00:00Z") == false)
    }

    @Test func openAtUsesThePlacesOwnDay() {
        #expect(openAt(cafe, "21:30", nil, "2026-08-18T00:30:00Z", zone: "America/New_York") == true)
        #expect(openAt(cafe, "21:30", nil, "2026-08-18T00:30:00Z") == false)
    }

    @Test func openUntilFromNow() {
        let monday = "2026-08-17T15:00:00Z"
        #expect(openUntil(cafe, "21:00", nil, monday) == true)
        #expect(openUntil(cafe, "22:00", nil, monday) == true)
        #expect(openUntil(cafe, "22:30", nil, monday) == false)
        #expect(openUntil(split, "22:00", nil, monday) == false)
    }

    @Test func openUntilFromNowFollowsASpanPastMidnight() {
        #expect(openUntil(bar, "01:00", nil, "2026-08-22T23:00:00Z") == true)
        #expect(openUntil(bar, "03:00", nil, "2026-08-22T23:00:00Z") == false)
        #expect(openUntil(bar, "02:00", nil, "2026-08-23T01:00:00Z") == true)
    }

    @Test func openUntilFromNowUsesThePlacesClock() {
        #expect(openUntil(cafe, "22:00", nil, "2026-08-17T23:00:00Z", zone: "America/New_York") == true)
        #expect(openUntil(cafe, "22:00", nil, "2026-08-17T23:00:00Z") == false)
    }

    @Test func openUntilOnANamedDay() {
        #expect(openUntil(cafe, "22:00", mon) == true)
        #expect(openUntil(cafe, "22:30", mon) == false)
        #expect(openUntil(cafe, "06:00", mon) == false)
        #expect(openUntil(cafe, "21:00", tue) == false)
        #expect(openUntil(split, "22:00", mon) == true)
        #expect(openUntil(bar, "01:00", sat) == true)
        #expect(openUntil(bar, "03:00", sat) == false)
        #expect(openUntil(bar, "01:00", sun) == false)
    }

    @Test func noAnswerWithoutASchedule() {
        #expect(openUntil(nil, "22:00", nil) == nil)
        #expect(openUntil(hours([]) { $0.isOpen24_7 = true }, "22:00", nil) == true)
        #expect(openAt(hours([]) { $0.isTemporarilyClosed = true }, "22:00", mon) == false)
        #expect(openAt(hours([]) { $0.isPermanentlyClosed = true }, "22:00", nil) == false)
        #expect(openAt(hours([]), "22:00", nil) == nil)
    }
}

/// `hours-filter.test.ts`.
struct HoursFilterTests {
    private func plain(_ text: String) -> String { text.replacingOccurrences(of: "\u{202F}", with: " ") }
    private func clock(_ time: String) -> String { TimeFormat.clock(time, omitZeroMinutes: true, locale: english) }

    @Test(arguments: [
        ("now", HoursFilter.now),
        ("until@22:00", .until(time: "22:00", day: nil)),
        ("at@06:30", .at(time: "06:30", day: nil)),
        ("at@09:00@6", .at(time: "09:00", day: 6)),
        ("until@00:00@5", .until(time: "00:00", day: 5)),
    ])
    func roundTrips(raw: String, filter: HoursFilter) {
        #expect(HoursFilter(raw) == filter)
        #expect(filter.serialized == raw)
    }

    @Test(arguments: ["", "1", "until", "until@25:00", "at@9:00", "at@09:00@7"])
    func rejects(raw: String) {
        #expect(HoursFilter(raw) == nil)
    }

    @Test func rejectsNil() {
        #expect(HoursFilter(nil) == nil)
    }

    @Test func labels() {
        #expect(HoursFilter.now.label(locale: english) == String(localized: "search.hours.openNow", locale: english))
        #expect(HoursFilter.until(time: "22:00", day: nil).label(locale: english)
            == String(localized: "search.hours.until \(clock("22:00"))", locale: english))
        #expect(HoursFilter.at(time: "06:30", day: nil).label(locale: english)
            == String(localized: "search.hours.at \(clock("06:30"))", locale: english))
        #expect(HoursFilter.at(time: "09:00", day: 6).label(locale: english)
            == String(localized: "search.hours.dayAt \("Sat") \(clock("09:00"))", locale: english))
        let fridayMidnight = plain(HoursFilter.until(time: "00:00", day: 5).label(locale: english))
        #expect(fridayMidnight.contains("Fri") && fridayMidnight.contains("12 AM"))
        #expect(plain(clock("06:30")) == "6:30 AM")
    }

    @Test func labelsInTheReadersLanguage() {
        let spanish = Locale(identifier: "es_ES")
        #expect(HoursFilter.at(time: "09:00", day: 6).label(locale: spanish).contains("sáb"))
    }

    @Test func weekdayLabelsFromSunday() {
        #expect((0..<7).map { HoursFilter.weekdayLabel($0, locale: english) } == ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"])
    }

    @Test func matches() {
        let cafe = hours([OpeningTime(day: mon, open: "07:00", close: "22:00")])
        let monday = at("2026-08-17T15:00:00Z")
        #expect(HoursFilter.now.matches(cafe, timezone: "UTC", now: monday) == true)
        #expect(HoursFilter.until(time: "22:30", day: nil).matches(cafe, timezone: "UTC", now: monday) == false)
        #expect(HoursFilter.at(time: "09:00", day: mon).matches(cafe, timezone: "UTC", now: monday) == true)
        #expect(HoursFilter.now.matches(nil, timezone: "UTC", now: monday) == nil)
    }
}

/// `search-filters.ts` and the pure parts of `search.store.ts`.
struct SearchFiltersTests {
    private let monday = at("2026-08-17T15:00:00Z")
    private let open = hours([OpeningTime(day: mon, open: "07:00", close: "22:00")])
    private let closed = hours([OpeningTime(day: tue, open: "07:00", close: "22:00")])
    private let builtIn = SearchFilters.builtIn(locale: english)

    private func filter(_ id: String, in filters: [SearchFilter]? = nil) -> SearchFilter {
        (filters ?? builtIn).first { $0.id == id }!
    }

    private let fields = [
        CategoryFieldDefinition(id: "outdoor_seating", key: "outdoor_seating", type: "check", label: "Outdoor seating"),
        CategoryFieldDefinition(id: "smoking", key: "smoking", type: "check", label: ""),
        CategoryFieldDefinition(id: "diet", key: "diet", type: "combo", label: "Diet",
                                options: [.init(value: "vegan_only", title: nil), .init(value: "vegetarian", title: "Veggie")]),
        CategoryFieldDefinition(id: "cuisine", key: "cuisine", type: "semiCombo", label: "Cuisine",
                                options: [.init(value: "thai", title: "Thai"), .init(value: "pizza", title: "Pizza")]),
        CategoryFieldDefinition(id: "access_simple", key: "access", type: "combo", label: "Access", options: []),
        CategoryFieldDefinition(id: "outdoor_seating_2", key: "outdoor_seating", type: "check", label: "Again"),
        CategoryFieldDefinition(id: "name", key: "name", type: "text", label: "Name"),
        CategoryFieldDefinition(id: "payment", key: "payment", type: "combo", label: "Payment"),
    ]

    @Test func builtInDefinitions() {
        #expect(builtIn.map(\.id) == ["hours", "access", "fee"])
        #expect(builtIn.map(\.kind) == [.custom, .multiSelect, .select])
        #expect(filter("hours").label == String(localized: "search.hours.label", locale: english))
        #expect(filter("access").label == String(localized: "place.osmTags.labels.access", locale: english))
        #expect(filter("access").options.map(\.value) == ["yes", "private", "permissive", "customers", "permit", "destination"])
        #expect(filter("access").options.first?.label == String(localized: "search.filters.access.public", locale: english))
        #expect(filter("fee").options.map(\.value) == ["free", "paid"])
        #expect(filter("access").defaultValue == .strings([]))
        #expect(filter("fee").defaultValue == nil)
    }

    @Test func builtInMatches() {
        let hours = filter("hours"), access = filter("access"), fee = filter("fee")
        #expect(hours.matches(place("a", hours: open), .string("now"), now: monday))
        #expect(!hours.matches(place("b", hours: closed), .string("now"), now: monday))
        #expect(hours.matches(place("c"), .string("now"), now: monday))
        #expect(hours.matches(place("d", hours: closed), nil, now: monday))

        #expect(access.matches(place("a"), .strings([])))
        #expect(access.matches(place("a", tags: ["access": "customers"]), .strings(["yes", "customers"])))
        #expect(!access.matches(place("a"), .strings(["yes"])))

        #expect(fee.matches(place("a", tags: ["fee": "no"]), .string("free")))
        #expect(!fee.matches(place("a", tags: ["fee": "yes"]), .string("free")))
        #expect(fee.matches(place("a", tags: ["fee": "yes"]), .string("paid")))
        #expect(fee.matches(place("a"), nil))
    }

    @Test func builtInServerFilters() {
        #expect(filter("hours").serverFilter(.string("now")) == ["hasHours": .bool(true)])
        #expect(filter("hours").serverFilter(.string("nonsense")) == nil)
        #expect(filter("access").serverFilter(.strings(["yes"])) == ["access": .strings(["yes"])])
        #expect(filter("access").serverFilter(.strings([])) == nil)
        #expect(filter("fee").serverFilter(.string("free")) == ["fee": .string("no")])
        #expect(filter("fee").serverFilter(.string("paid")) == ["fee": .string("yes")])
        #expect(filter("fee").serverFilter(nil) == nil)
    }

    @Test func filterableFields() {
        #expect(SearchFilters.isFilterable(CategoryFieldDefinition(id: "a", key: "a", type: "check", label: "")))
        #expect(SearchFilters.isFilterable(CategoryFieldDefinition(id: "a", key: "a", type: "radio", label: "", options: [])))
        #expect(!SearchFilters.isFilterable(CategoryFieldDefinition(id: "a", key: "a", type: "combo", label: "")))
        #expect(!SearchFilters.isFilterable(CategoryFieldDefinition(id: "a", key: "a", type: "text", label: "", options: [])))
    }

    @Test func generatesFiltersFromFields() {
        let generated = SearchFilters.fromFields(fields)
        #expect(generated.map(\.id) == ["tag:outdoor_seating", "tag:smoking", "tag:diet", "tag:cuisine"])
        #expect(generated.map(\.kind) == [.toggle, .toggle, .select, .multiSelect])
        #expect(generated[0].label == "Outdoor seating")
        #expect(generated[1].label == OsmTagLabels.label("smoking"))
        #expect(generated[2].label == OsmTagLabels.label("diet"))
        #expect(generated[2].options == [.init(label: "Vegan Only", value: "vegan_only"), .init(label: "Veggie", value: "vegetarian")])
        #expect(generated[0].defaultValue == .bool(false))
        #expect(generated[3].defaultValue == .strings([]))
    }

    @Test func generatedMatchesAndServerForms() {
        let generated = SearchFilters.fromFields(fields)
        let check = filter("tag:outdoor_seating", in: generated)
        let combo = filter("tag:diet", in: generated)
        let semi = filter("tag:cuisine", in: generated)

        #expect(check.matches(place("a"), .bool(false)))
        #expect(check.matches(place("a", tags: ["outdoor_seating": "yes"]), .bool(true)))
        #expect(!check.matches(place("a", tags: ["outdoor_seating": "no"]), .bool(true)))
        #expect(check.serverFilter(.bool(true)) == ["tag:outdoor_seating": .string("yes")])
        #expect(check.serverFilter(.bool(false)) == nil)

        #expect(combo.matches(place("a", tags: ["diet": "vegetarian"]), .string("vegetarian")))
        #expect(!combo.matches(place("a", tags: ["diet": "vegan_only"]), .string("vegetarian")))
        #expect(combo.serverFilter(.string("vegetarian")) == ["tag:diet": .string("vegetarian")])

        #expect(semi.matches(place("a", tags: ["cuisine": "burger; pizza"]), .strings(["thai", "pizza"])))
        #expect(!semi.matches(place("a", tags: ["cuisine": "burger"]), .strings(["thai"])))
        #expect(!semi.matches(place("a"), .strings(["thai"])))
        #expect(semi.matches(place("a"), .strings([])))
        #expect(semi.serverFilter(.strings(["thai"])) == nil)
    }

    @Test func sorts() {
        let origin = Coordinates(lat: 0, lng: 0)
        let far = place("far", rating: 3, center: Coordinates(lat: 1, lng: 1))
        let near = place("near", center: Coordinates(lat: 0.1, lng: 0))
        let mid = place("mid", rating: 4.5, center: Coordinates(lat: 0.5, lng: 0))
        let places = [far, near, mid]

        #expect(SearchSort.relevance.sorted(places, from: origin).map(\.id) == ["far", "near", "mid"])
        #expect(SearchSort.distance.sorted(places, from: origin).map(\.id) == ["near", "mid", "far"])
        #expect(SearchSort.rating.sorted(places, from: origin).map(\.id) == ["mid", "far", "near"])
        #expect(SearchSort.available(in: places) == [.relevance, .distance, .rating])
        #expect(SearchSort.available(in: [near]) == [.relevance, .distance])
        #expect(SearchSort.allCases.map(\.serverValue) == ["relevance", "distance", nil])
        #expect(SearchSort.distance.label(locale: english) == String(localized: "search.sort.distance", locale: english))
    }

    @Test func greatCircleDistance() {
        let distance = SearchFilters.distance(from: Coordinates(lat: 0, lng: 0), to: Coordinates(lat: 0, lng: 1))
        #expect(abs(distance - 111_195) < 1)
        #expect(SearchContext.nearby.distanceOrigin(mapCenter: Coordinates(lat: 1, lng: 1), user: Coordinates(lat: 2, lng: 2)).lat == 2)
        #expect(SearchContext.nearby.distanceOrigin(mapCenter: Coordinates(lat: 1, lng: 1), user: nil).lat == 1)
        #expect(SearchContext.map.distanceOrigin(mapCenter: Coordinates(lat: 1, lng: 1), user: Coordinates(lat: 2, lng: 2)).lat == 1)
    }

    @Test func filteredResultsSplitByHours() {
        let places = [
            place("unlisted-near", center: Coordinates(lat: 0.1, lng: 0)),
            place("open-far", tags: ["fee": "no"], hours: open, center: Coordinates(lat: 2, lng: 0)),
            place("closed", hours: closed, center: Coordinates(lat: 0, lng: 0)),
            place("open-near", hours: open, center: Coordinates(lat: 0.5, lng: 0)),
        ]
        let values: [String: FilterValue] = ["hours": .string("now")]
        let origin = Coordinates(lat: 0, lng: 0)

        let relevance = SearchFilters.filtered(places, filters: builtIn, values: values, sort: .relevance, origin: origin, now: monday)
        #expect(relevance.map(\.id) == ["open-far", "open-near", "unlisted-near"])
        #expect(SearchFilters.unlistedHoursStart(relevance, values: values, now: monday) == 2)

        let byDistance = SearchFilters.filtered(places, filters: builtIn, values: values, sort: .distance, origin: origin, now: monday)
        #expect(byDistance.map(\.id) == ["open-near", "open-far", "unlisted-near"])

        let unfiltered = SearchFilters.filtered(places, filters: builtIn, values: [:], sort: .relevance, origin: origin, now: monday)
        #expect(unfiltered.map(\.id) == places.map(\.id))
        #expect(SearchFilters.unlistedHoursStart(unfiltered, values: [:], now: monday) == nil)

        let free = SearchFilters.filtered(places, filters: builtIn, values: ["fee": .string("free")], sort: .relevance,
                                          origin: origin, now: monday)
        #expect(free.map(\.id) == ["open-far"])
    }

    @Test func previewsAnHoursFilter() {
        let places = [
            place("open", hours: open),
            place("open-paid", tags: ["fee": "yes"], hours: open),
            place("closed", hours: closed),
            place("unlisted"),
        ]
        #expect(SearchFilters.previewHours("now", places: places, filters: builtIn, values: [:], now: monday)
            == HoursPreview(matches: 2, unlisted: 1))
        #expect(SearchFilters.previewHours("now", places: places, filters: builtIn, values: ["fee": .string("free")], now: monday)
            == HoursPreview(matches: 0, unlisted: 0))
        #expect(SearchFilters.previewHours("now", places: places, filters: builtIn, values: ["hours": .string("at@06:00@1")], now: monday)
            == HoursPreview(matches: 2, unlisted: 1))
        #expect(SearchFilters.previewHours("bogus", places: places, filters: builtIn, values: [:], now: monday) == HoursPreview())
    }

    @Test func countsActiveFilters() {
        let all = builtIn + SearchFilters.fromFields(fields)
        let values: [String: FilterValue] = [
            "hours": .string("now"), "access": .strings([]), "fee": .string("free"),
            "tag:outdoor_seating": .bool(true), "tag:smoking": .bool(false),
        ]
        #expect(SearchFilters.activeCount(filters: all, values: values) == 2)
        #expect(SearchFilters.hasActive(filters: all, values: [:], sort: .relevance) == false)
        #expect(SearchFilters.hasActive(filters: all, values: [:], sort: .distance))
        #expect(SearchFilters.hasActive(filters: all, values: ["hours": .string("now")], sort: .relevance))
    }

    @Test func serverParams() {
        let all = builtIn + SearchFilters.fromFields(fields)
        #expect(SearchFilters.serverParams(filters: all, values: [:], sort: .rating) == ServerFilterParams())
        let values: [String: FilterValue] = [
            "hours": .string("now"), "access": .strings(["yes"]), "fee": .string("paid"),
            "tag:outdoor_seating": .bool(true), "tag:diet": .string("vegetarian"), "tag:cuisine": .strings(["thai"]),
        ]
        #expect(SearchFilters.serverParams(filters: all, values: values, sort: .distance) == ServerFilterParams(
            sort: "distance",
            filter: ["hasHours": .bool(true), "access": .strings(["yes"]), "fee": .string("yes")],
            tags: ["outdoor_seating": "yes", "diet": "vegetarian"]
        ))
    }

    @Test func serverParamsEncodeAsTheBodyExpects() throws {
        let params = ServerFilterParams(sort: "relevance", filter: ["access": .strings(["yes"]), "hasHours": .bool(true)])
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        let json = String(decoding: try encoder.encode(params), as: UTF8.self)
        #expect(json == #"{"filter":{"access":["yes"],"hasHours":true},"sort":"relevance"}"#)
    }
}

/// `filter-query.test.ts`.
struct FilterQueryTests {
    private let filters = [
        SearchFilter(id: "wifi", kind: .toggle, defaultValue: .bool(false)),
        SearchFilter(id: "cuisine", kind: .multiSelect, defaultValue: .strings([])),
        SearchFilter(id: "hours", kind: .select, defaultValue: .string("any")),
    ]

    @Test func leavesOutTheDefaultSortAndUntouchedFilters() {
        let untouched: [String: FilterValue] = ["wifi": .bool(false), "cuisine": .strings([]), "hours": .string("any")]
        #expect(FilterQuery.query(filters: filters, values: untouched, sort: .relevance).isEmpty)
        #expect(FilterQuery.query(filters: filters, values: [:], sort: .relevance).isEmpty)
    }

    @Test func writesEachKindOfFilterInItsOwnForm() {
        let values: [String: FilterValue] = ["wifi": .bool(true), "cuisine": .strings(["thai", "pizza"]), "hours": .string("now")]
        #expect(FilterQuery.query(filters: filters, values: values, sort: .distance)
            == ["sort": "distance", "f.wifi": "1", "f.cuisine": "thai,pizza", "f.hours": "now"])
    }

    @Test func ignoresParamsThatAreNotFiltersItKnows() {
        #expect(FilterQuery.parse(key: "q", raw: "coffee", filters: filters) == nil)
        #expect(FilterQuery.parse(key: "f.unknown", raw: "1", filters: filters) == nil)
    }

    @Test func readsAToggleFrom1OrYes() {
        #expect(FilterQuery.parse(key: "f.wifi", raw: "1", filters: filters) == .init(id: "wifi", value: .bool(true)))
        #expect(FilterQuery.parse(key: "f.wifi", raw: "yes", filters: filters) == .init(id: "wifi", value: .bool(true)))
        #expect(FilterQuery.parse(key: "f.wifi", raw: "0", filters: filters) == .init(id: "wifi", value: .bool(false)))
    }

    @Test func readsAListAndASingleValue() {
        #expect(FilterQuery.parse(key: "f.cuisine", raw: "thai,,pizza", filters: filters)
            == .init(id: "cuisine", value: .strings(["thai", "pizza"])))
        #expect(FilterQuery.parse(key: "f.hours", raw: "now", filters: filters) == .init(id: "hours", value: .string("now")))
    }

    @Test func stillReadsTheOldOpenNowLink() {
        #expect(FilterQuery.parse(key: "f.openNow", raw: "1", filters: []) == .init(id: "hours", value: .string("now")))
    }

    @Test func roundTripsWhatItWrites() {
        let values: [String: FilterValue] = ["wifi": .bool(true), "cuisine": .strings(["thai", "pizza"]), "hours": .string("now")]
        let query = FilterQuery.query(filters: filters, values: values, sort: .relevance)
        #expect(FilterQuery.restore(query, filters: filters).values == values)
    }

    @Test func restoresSortAndFiltersFromARoute() {
        let query = ["q": "coffee", "sort": "distance", "f.hours": "now", "f.nope": "1", "f.openNow": "1"]
        let restored = FilterQuery.restore(query, filters: filters)
        #expect(restored.sort == .distance)
        #expect(restored.values == ["hours": .string("now")])
        #expect(FilterQuery.params(in: query) == ["sort": "distance", "f.hours": "now", "f.nope": "1", "f.openNow": "1"])
        #expect(FilterQuery.prefixed(["hours": "now", "tag:wifi": "yes"]) == ["f.hours": "now", "f.tag:wifi": "yes"])
    }
}

/// `query-intent.test.ts` and the Browse suggestion's title.
struct QueryIntentFiltersTests {
    private let cafe = QueryIntent.Named(id: "amenity/cafe", name: "Cafe")

    @Test func turnsOpenNowAndEachTagIntoAResultsFilter() {
        let intent = QueryIntent(intent: .browse, category: cafe,
                                 tags: ["internet_access": "wlan", "internet_access:fee": "no"], openNow: true)
        #expect(QueryIntentFilters.filters(for: intent)
            == ["hours": "now", "tag:internet_access": "wlan", "tag:internet_access:fee": "no"])
    }

    @Test func turnsATimeIntoTheHoursFilter() {
        #expect(QueryIntentFilters.filters(for: QueryIntent(intent: .browse, category: cafe, openUntil: "22:00")) == ["hours": "until@22:00"])
        #expect(QueryIntentFilters.filters(for: QueryIntent(intent: .browse, category: cafe, openAt: "06:00")) == ["hours": "at@06:00"])
    }

    @Test func asksForNoFiltersWhenTheIntentHasNone() {
        #expect(QueryIntentFilters.filters(for: QueryIntent(intent: .lookup, residual: "starbucks")).isEmpty)
    }

    @Test func browseTitle() {
        let intent = QueryIntent(intent: .browse, category: cafe,
                                 attributes: [.init(id: "outdoor_seating", name: "Outdoor seating")], openNow: true)
        let openNow = String(localized: "palette.commands.search.browse.openNow", locale: english)
        #expect(QueryIntentFilters.browseTitle(for: intent, locale: english) == "Cafe · Outdoor seating · \(openNow)")

        let until = QueryIntent(intent: .browse, category: cafe, openUntil: "22:00")
        let time = TimeFormat.clock("22:00", omitZeroMinutes: true, locale: english)
        #expect(QueryIntentFilters.browseTitle(for: until, locale: english)
            == "Cafe · " + String(localized: "palette.commands.search.browse.openUntil \(time)", locale: english))

        #expect(QueryIntentFilters.browseTitle(for: QueryIntent(intent: .browse), locale: english) == nil)
        #expect(QueryIntentFilters.browseTitle(for: QueryIntent(intent: .lookup, category: cafe), locale: english) == nil)
    }
}
