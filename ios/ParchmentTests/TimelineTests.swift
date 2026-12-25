import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private let calendar: Calendar = {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(identifier: "America/New_York")!
    calendar.locale = Locale(identifier: "en_US")
    return calendar
}()

private func date(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 0, _ min: Int = 0) -> Date {
    calendar.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min))!
}

private func iso(_ y: Int, _ m: Int, _ d: Int, _ h: Int, _ min: Int) -> String { ISODate.format(date(y, m, d, h, min)) }

private func stop(_ id: String, _ start: String) -> LocationHistoryEntry {
    .stop(LocationHistoryStop(id: id, coordinate: Coordinates(lat: 0, lng: 0), startTime: start, endTime: start, duration: 600))
}

private func drive(_ id: String, _ start: String, distance: Double = 1000) -> LocationHistoryEntry {
    .segment(LocationHistorySegment(id: id, mode: "driving", startTime: start, endTime: start, duration: 3600, distance: distance, geometry: []))
}

/// `timeline-range.test.ts`, plus the range moves of `Timeline.vue`.
struct TimelineRangeTests {
    @Test func spansTheLocalDayThatHoldsTheDate() {
        let range = TimelineRanges.day(date(2026, 3, 10, 15, 30), calendar: calendar)
        #expect(range.start == date(2026, 3, 10))
        #expect(range.end == date(2026, 3, 11).addingTimeInterval(-0.001))
    }

    @Test func widensASingleDayTo14DaysEitherSide() {
        let stats = TimelineRanges.stats(for: TimelineRanges.day(date(2026, 3, 15), calendar: calendar), calendar: calendar)
        #expect(stats.start == date(2026, 3, 1))
        #expect(stats.end == date(2026, 3, 30).addingTimeInterval(-0.001))
    }

    @Test func keepsARangeAlreadyWiderThanTheChartWindow() {
        let range = TimelineRange(start: date(2026, 1, 1), end: date(2026, 3, 1))
        #expect(TimelineRanges.stats(for: range, calendar: calendar) == range)
    }

    @Test func cacheKeyDiffersWhenEitherBoundDiffers() {
        let a = TimelineRanges.day(date(2026, 3, 10), calendar: calendar)
        #expect(TimelineRanges.cacheKey(a) == TimelineRanges.cacheKey(TimelineRanges.day(date(2026, 3, 10, 9), calendar: calendar)))
        #expect(TimelineRanges.cacheKey(a) != TimelineRanges.cacheKey(TimelineRanges.day(date(2026, 3, 11), calendar: calendar)))
    }

    @Test func shiftsByTheRangesLengthInWholeDays() {
        let day = TimelineRanges.day(date(2026, 3, 10), calendar: calendar)
        #expect(TimelineRanges.shift(day, by: -1, calendar: calendar) == TimelineRanges.day(date(2026, 3, 9), calendar: calendar))
        let week = TimelineRanges.preset(.week, now: date(2026, 3, 11), calendar: calendar)
        let next = TimelineRanges.shift(week, by: 1, calendar: calendar)
        #expect(next.start == date(2026, 3, 15))
        #expect(TimelineRanges.matchingPreset(next, now: date(2026, 3, 11), calendar: calendar) == nil)
    }

    @Test func presetsFollowTheLocalesWeekAndMatchOnlyTheirOwnDays() {
        let now = date(2026, 3, 11, 12)
        #expect(TimelineRanges.preset(.week, now: now, calendar: calendar).start == date(2026, 3, 8))
        var monday = calendar
        monday.firstWeekday = 2
        #expect(TimelineRanges.preset(.week, now: now, calendar: monday).start == date(2026, 3, 9))
        #expect(TimelineRanges.preset(.month, now: now, calendar: calendar).start == date(2026, 3, 1))
        for preset in TimelinePreset.allCases {
            #expect(TimelineRanges.matchingPreset(TimelineRanges.preset(preset, now: now, calendar: calendar), now: now, calendar: calendar) == preset)
        }
    }

    @Test func readsADayQueryAndIgnoresAnythingElse() {
        #expect(TimelineRanges.day(query: "2026-11-02", calendar: calendar)?.start == date(2026, 11, 2))
        #expect(TimelineRanges.day(query: "2026-02-30", calendar: calendar) == nil)
        #expect(TimelineRanges.day(query: "yesterday", calendar: calendar) == nil)
        #expect(TimelineRanges.day(query: nil, calendar: calendar) == nil)
        #expect(TimelineRanges.dayKey(date(2026, 1, 5, 23, 59), calendar: calendar) == "2026-01-05")
    }
}

/// `timeline-days.test.ts`.
struct TimelineDaysTests {
    @Test func foldsAnEntryThatBeganBeforeTheRangeIntoTheFirstDay() {
        let days = TimelineDays.group([drive("a", iso(2026, 6, 7, 23, 39)), stop("b", iso(2026, 6, 8, 0, 40))],
                                      rangeStart: date(2026, 6, 8), calendar: calendar)
        #expect(days.count == 1)
        #expect(days[0].key == "2026-06-08" && days[0].summary.places == 1)
        #expect(days[0].entries.map(\.id) == ["segment:a", "stop:b"])
    }

    @Test func splitsAMultiDayRangeAndTotalsEachDay() {
        let days = TimelineDays.group([stop("a", iso(2026, 6, 8, 9, 0)), drive("b", iso(2026, 6, 8, 10, 0), distance: 1200),
                                       drive("c", iso(2026, 6, 9, 10, 0), distance: 500)],
                                      rangeStart: date(2026, 6, 8), calendar: calendar)
        #expect(days.map { [$0.key, "\($0.summary.places)", "\(Int($0.summary.distance))"] } == [["2026-06-08", "1", "1200"], ["2026-06-09", "0", "500"]])
    }

    @Test func labelsRangesWithTheYearOnlyOutsideThisOne() {
        let now = date(2026, 11, 24, 12)
        let locale = Locale(identifier: "en_US")
        func label(_ a: Date, _ b: Date) -> String {
            TimelineDays.rangeLabel(TimelineRange(start: a, end: b), now: now, calendar: calendar, locale: locale)
                .replacingOccurrences(of: "\u{2009}", with: " ")
        }
        #expect(label(date(2026, 6, 8), date(2026, 6, 8, 23)) == "Mon, Jun 8")
        #expect(label(date(2026, 6, 1), date(2026, 6, 7, 23)) == "Jun 1 – 7")
        #expect(label(date(2026, 5, 28), date(2026, 6, 3, 23)) == "May 28 – Jun 3")
        #expect(label(date(2025, 6, 8), date(2025, 6, 8, 23)) == "Sun, Jun 8, 2025")
    }

    @Test func mapsEveryModeToItsSentence() {
        #expect(["driving", "motorcycle", "truck", "cycling", "transit", "flight", "walking", "unknown", "ferry"].map { TimelineSegmentMode($0).rawValue }
            == ["driving", "driving", "driving", "cycling", "transit", "flight", "walking", "unknown", "unknown"])
    }

    @Test func roundsDistancesToWholeUnitsFromTen() {
        #expect(TimelineDays.distancePrecision(9_999) == 1)
        #expect(TimelineDays.distancePrecision(10_000) == 0)
        let locale = Locale(identifier: "en_US")
        #expect(TimelineDays.formatDistance(1_234, units: .metric, locale: locale) == "1.2 km")
        #expect(TimelineDays.formatDistance(12_345, units: .metric, locale: locale) == "12 km")
    }

    @Test func scalesBarsBySquareRootWithFloors() {
        #expect(TimelineDays.barHeight(0, max: 100) == 0.04)
        #expect(TimelineDays.barHeight(1, max: 10_000) == 0.08)
        #expect(TimelineDays.barHeight(2_500, max: 10_000) == 0.5)
    }

    @Test func compactDurationsUseTheGivenUnits() {
        let units = DurationUnits(minutes: "min", hours: "h", hourMinutes: "min", hoursLong: "h")
        #expect([30, 240, 3900].map { DurationFormat.compact($0, units: units, lessThanMinute: "<1min") } == ["<1min", "4min", "1h 5min"])
    }
}

/// The Dawarich half of `hydrateE2eeConfigs`, against an envelope the web sealed.
struct DawarichConfigTests {
    private static let seed = Data(hex: "0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f20")
    private static let envelope = "AgGHQqSUMEB2L873iVKJfoMehyGNO7u8bI7jyd19D2ov0SCryHtjLmILfQD3AjFaX0sNX/i0sLOW3qKyXO88U/t/Bnr6NJFl2eiLkXaH2LVoCzc+lyPqTCCQHP6CXd0="

    @Test func opensTheWebsEnvelope() {
        let credentials = DawarichConfig.open(Self.envelope, seed: Self.seed, userId: "user-fixture")
        #expect(credentials == DawarichCredentials(url: "https://dawarich.example.org", apiToken: "fixture-token"))
        #expect(credentials?.headers == ["X-Integration-Endpoint": "https://dawarich.example.org", "X-Integration-Token": "fixture-token"])
    }

    @Test func refusesAnotherUsersOrSeedsEnvelope() {
        #expect(DawarichConfig.open(Self.envelope, seed: Self.seed, userId: "someone-else") == nil)
        #expect(DawarichConfig.open(Self.envelope, seed: Data(repeating: 9, count: 32), userId: "user-fixture") == nil)
    }

    @Test func readsTheCapabilityFromTheRecord() throws {
        let json = #"{"integrationId":"dawarich","scheme":"user-e2ee","config":{},"capabilities":[{"id":"locationHistory","active":true,"metadata":null}],"encryptedConfig":"x"}"#
        let record = try JSONDecoder().decode(ConfiguredIntegration.self, from: Data(json.utf8))
        #expect(record.isActive("locationHistory"))
        #expect(!record.isActive("search"))
        #expect(record.encryptedConfig == "x")
    }
}

/// Lenient decoding of `LocationHistory`.
struct LocationHistoryDecodingTests {
    @Test func skipsUnknownEntriesAndKeepsTheRest() throws {
        let json = #"""
        {"range":{"start":"a","end":"b"},"source":{"integrationId":"dawarich"},
         "entries":[{"type":"stop","id":"s","name":null,"address":null,"coordinate":{"lat":1,"lng":2},"startTime":"t","endTime":"t","duration":5},
                    {"type":"flight","id":"f"},
                    {"type":"segment","id":"g","mode":"cycling","startTime":"t","endTime":"t","duration":5,"distance":9,"geometry":[{"lat":1,"lng":2}],"extra":1}],
         "dailyStats":[{"date":"2026-01-01","distance":1,"duration":2}]}
        """#
        let history = try JSONDecoder().decode(LocationHistory.self, from: Data(json.utf8))
        #expect(history.entries.map(\.id) == ["stop:s", "segment:g"])
        #expect(history.dailyStats.count == 1)
    }

    @Test func readsATripWithoutTransitLegs() throws {
        let trip = try segment(#""mode":"driving""#)
        #expect(trip.transitLegs == nil)
        #expect(TimelineRide(trip) == nil)
    }

    @Test func readsTransitLegsAndDropsOneThatDoesNot() throws {
        let trip = try segment(#"""
        "mode":"transit","transitLegs":[
          {"line":{"name":"R","color":"FCCC0A","textColor":"000000","routeType":"subway"},
           "from":{"name":"Atlantic Av–Barclays Ctr","coordinate":{"lat":40.684,"lng":-73.9776}},
           "to":{"name":"25 St","coordinate":{"lat":40.6604,"lng":-73.998}},
           "startTime":"t","endTime":"t","geometry":[{"lat":40.684,"lng":-73.9776},{"lat":40.6604,"lng":-73.998}]},
          {"line":{"name":"Q"}}]
        """#)
        let leg = try #require(trip.transitLegs?.first)
        #expect(trip.transitLegs?.count == 1)
        #expect(leg.line == LocationHistoryTransitLine(name: "R", color: "FCCC0A", textColor: "000000", routeType: "subway"))
        #expect(leg.to.name == "25 St")
        #expect(leg.geometry.count == 2)
    }

    @Test func readsAFlightByItsAirports() throws {
        let trip = try segment(#""mode":"flight","flight":{"from":{"name":"LaGuardia Airport","code":"LGA"},"to":{"name":"Raleigh","code":null}}"#)
        #expect(trip.flight?.from == LocationHistoryFlightEnd(name: "LaGuardia Airport", code: "LGA"))
        let flight = try #require(TimelineFlight(trip))
        #expect(flight.stations == "LGA → Raleigh")
        #expect(flight.label == "Flew from LGA to Raleigh")
    }

    @Test func isNoNamedFlightWithAnEndUnknown() throws {
        #expect(TimelineFlight(try segment(#""mode":"flight","flight":{"from":{"name":"LaGuardia Airport","code":"LGA"},"to":null}"#)) == nil)
        #expect(TimelineFlight(try segment(#""mode":"flight""#)) == nil)
    }

    @Test func readsAStayAtASavedPlace() throws {
        let json = #"{"entries":[{"type":"stop","id":"s","name":"Home","coordinate":{"lat":1,"lng":2},"startTime":"t","endTime":"t","duration":5,"bookmarkId":"bm-home"}]}"#
        let history = try JSONDecoder().decode(LocationHistory.self, from: Data(json.utf8))
        guard case .stop(let stop) = try #require(history.entries.first) else { throw CancellationError() }
        #expect(stop.bookmarkId == "bm-home")
    }

    @Test func keepsATripWhoseLegsAreMalformed() throws {
        #expect(try segment(#""mode":"transit","transitLegs":"soon""#).transitLegs == nil)
    }

    private func segment(_ fields: String) throws -> LocationHistorySegment {
        let json = #"{"entries":[{"type":"segment","id":"g","startTime":"t","endTime":"t","duration":5,"distance":9,"geometry":[],"#
            + fields + "}]}"
        let history = try JSONDecoder().decode(LocationHistory.self, from: Data(json.utf8))
        guard case .segment(let segment) = try #require(history.entries.first) else { throw CancellationError() }
        return segment
    }
}

/// A trip matched to scheduled transit, as its row and the map show it.
struct TimelineRideTests {
    private func leg(_ line: String, _ from: String, _ to: String, color: String? = nil) -> LocationHistoryTransitLeg {
        LocationHistoryTransitLeg(line: LocationHistoryTransitLine(name: line, color: color, textColor: nil, routeType: "subway"),
                                  from: LocationHistoryStation(name: from, coordinate: Coordinates(lat: 0, lng: 0)),
                                  to: LocationHistoryStation(name: to, coordinate: Coordinates(lat: 1, lng: 1)),
                                  startTime: "t", endTime: "t", geometry: [Coordinates(lat: 0, lng: 0), Coordinates(lat: 1, lng: 1)])
    }

    private func trip(_ legs: [LocationHistoryTransitLeg]?) -> LocationHistorySegment {
        LocationHistorySegment(id: "g", mode: "transit", startTime: "t", endTime: "t", duration: 60, distance: 100, geometry: [],
                               transitLegs: legs)
    }

    @Test func namesTheFirstBoardingAndLastAlightingStation() throws {
        let ride = try #require(TimelineRide(trip([leg("R", "Atlantic Av–Barclays Ctr", "36 St"), leg("D", "36 St", "Bay Pkwy")])))
        #expect(ride.stations == "Atlantic Av–Barclays Ctr → Bay Pkwy")
        #expect(ride.label == "Rode the R, D from Atlantic Av–Barclays Ctr to Bay Pkwy")
    }

    @Test func isNoRideWithoutLegs() {
        #expect(TimelineRide(trip([])) == nil)
        #expect(TimelineRide(trip(nil)) == nil)
    }

    @Test func drawsEachLegWithItsLineColour() {
        let drawing = TimelineDrawing(entries: [.segment(trip([leg("R", "a", "b", color: "FCCC0A"), leg("B", "b", "c")]))])
        #expect(drawing.rides.map(\.lineColor) == ["FCCC0A", nil])
        #expect(drawing.paths.isEmpty)
    }
}

@MainActor
private final class FakeHistory: LocationHistoryFetching {
    var calls: [TimelineRange] = []
    var pending: [CheckedContinuation<LocationHistory, Error>] = []
    var failWith: Error?

    func history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials) async throws -> LocationHistory {
        calls.append(range)
        if let failWith { throw failWith }
        return try await withCheckedThrowingContinuation { pending.append($0) }
    }

    func placeVisits(_ request: PlaceVisitRequest, credentials: DawarichCredentials) async throws -> PlaceVisitHistory {
        throw ApiError.emptyResponse
    }
}

private func answer(_ id: String) -> LocationHistory {
    LocationHistory(entries: [stop(id, "2026-03-10T12:00:00Z")], dailyStats: [])
}

/// `timeline.store.ts`: the cache, its eviction and the newest-request rule.
@MainActor
struct TimelineStoreTests {
    private let credentials = DawarichCredentials(url: "https://d.example", apiToken: "t")

    private func settle() async {
        for _ in 0..<5 { await Task.yield() }
    }

    @Test func paintsACachedRangeWithoutARequest() async {
        let fake = FakeHistory()
        let store = TimelineStore(fetcher: fake, credentials: { self.credentials }, onTrackerDown: {}, calendar: calendar)
        let day = TimelineRanges.day(date(2026, 3, 10), calendar: calendar)
        store.setRange(day)
        await settle()
        fake.pending.removeFirst().resume(returning: answer("a"))
        await settle()
        store.setRange(TimelineRanges.shift(day, by: 1, calendar: calendar))
        await settle()
        fake.pending.removeFirst().resume(returning: answer("b"))
        await settle()
        store.setRange(day)
        #expect(fake.calls.count == 2)
        #expect(store.entries.map(\.id) == ["stop:a"])
        #expect(!store.isLoading)
    }

    @Test func dropsTheLeastRecentlyUsedPastEight() async {
        let fake = FakeHistory()
        let store = TimelineStore(fetcher: fake, credentials: { self.credentials }, onTrackerDown: {}, calendar: calendar)
        let first = TimelineRanges.day(date(2026, 3, 1), calendar: calendar)
        for i in 0..<9 {
            store.setRange(TimelineRanges.shift(first, by: i, calendar: calendar))
            await settle()
            fake.pending.removeFirst().resume(returning: answer("\(i)"))
            await settle()
        }
        store.setRange(TimelineRanges.shift(first, by: 1, calendar: calendar))
        await settle()
        #expect(fake.calls.count == 9)
        store.setRange(first)
        await settle()
        #expect(fake.calls.count == 10)
    }

    @Test func appliesOnlyTheNewestAnswer() async {
        let fake = FakeHistory()
        let store = TimelineStore(fetcher: fake, credentials: { self.credentials }, onTrackerDown: {}, calendar: calendar)
        let day = TimelineRanges.day(date(2026, 3, 10), calendar: calendar)
        store.setRange(day)
        await settle()
        store.setRange(TimelineRanges.shift(day, by: 1, calendar: calendar))
        await settle()
        fake.pending[1].resume(returning: answer("new"))
        await settle()
        fake.pending[0].resume(returning: answer("old"))
        await settle()
        #expect(store.entries.map(\.id) == ["stop:new"])
    }

    @Test func marksTheTrackerDownOn502AndSendsNothingWithoutCredentials() async {
        let fake = FakeHistory()
        fake.failWith = ApiError.status(502, message: "upstream")
        var marked = 0
        let store = TimelineStore(fetcher: fake, credentials: { self.credentials }, onTrackerDown: { marked += 1 }, calendar: calendar)
        store.load()
        await settle()
        #expect(store.failure == .trackerDown && marked == 1 && store.data == nil)

        let locked = TimelineStore(fetcher: fake, credentials: { nil }, onTrackerDown: {}, calendar: calendar)
        locked.load()
        #expect(locked.failure == .failed)
        #expect(fake.calls.count == 1)
    }
}

/// `usePlaceVisitHistory.ts` and `PlaceVisitHistoryTab.vue`'s labels and grouping.
struct PlaceVisitsTests {
    private let units = DurationUnits(minutes: "min", hours: "h", hourMinutes: "m", hoursLong: "hr")

    private func visit(_ id: String, _ start: String, duration: Double? = nil, end: String? = nil) -> PlaceVisitSummary {
        PlaceVisitSummary(id: id, startTime: start, endTime: end ?? start, duration: duration)
    }

    @Test func labelsTotalTimeInMinutesHoursThenDays() {
        let days: (Int) -> String = { "\($0) days" }
        #expect(PlaceVisits.totalDuration(1_790, units: units, days: days) == "30 min")
        #expect(PlaceVisits.totalDuration(3_600, units: units, days: days) == "1 hr")
        #expect(PlaceVisits.totalDuration(47 * 3600, units: units, days: days) == "47 hr")
        #expect(PlaceVisits.totalDuration(48 * 3600, units: units, days: days) == "2 days")
    }

    @Test func labelsAVisitInSecondsMinutesThenHours() {
        #expect(PlaceVisits.visitDuration(visit("a", "t", duration: 45), units: units, seconds: "s") == "45s")
        #expect(PlaceVisits.visitDuration(visit("a", "t", duration: 1_500), units: units, seconds: "s") == "25 min")
        #expect(PlaceVisits.visitDuration(visit("a", "t", duration: 3_900), units: units, seconds: "s") == "1h 5m")
        #expect(PlaceVisits.visitDuration(visit("a", "t", duration: 7_200), units: units, seconds: "s") == "2h")
        #expect(PlaceVisits.visitDuration(visit("a", "2026-03-10T12:00:00Z", end: "2026-03-10T12:10:00Z"), units: units, seconds: "s") == "10 min")
    }

    @Test func groupsVisitsByLocalDayNewestFirst() {
        let days = PlaceVisits.byDay([visit("c", iso(2026, 3, 10, 18, 0)), visit("b", iso(2026, 3, 10, 9, 0)), visit("a", iso(2026, 3, 2, 23, 30))],
                                     calendar: calendar)
        #expect(days.map(\.key) == ["2026-03-10", "2026-03-02"])
        #expect(days[0].visits.map(\.id) == ["c", "b"])
    }
}

@MainActor
private final class FakeVisits: LocationHistoryFetching {
    var calls: [PlaceVisitRequest] = []
    var answer = PlaceVisitHistory(totalVisits: 0, totalDuration: 0, recentVisits: [])
    var fails = false

    func history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials) async throws -> LocationHistory {
        throw ApiError.emptyResponse
    }

    func placeVisits(_ request: PlaceVisitRequest, credentials: DawarichCredentials) async throws -> PlaceVisitHistory {
        calls.append(request)
        if fails { throw ApiError.status(502, message: nil) }
        return answer
    }
}

@MainActor
struct PlaceVisitsStoreTests {
    private let request = PlaceVisitRequest(center: Coordinates(lat: 35.2, lng: -80.8), bounds: nil)

    @Test func asksOnceWithUpTo100AndHidesWhenNeverVisitedOrFailing() async {
        let fake = FakeVisits()
        let store = PlaceVisitsStore(fetcher: fake, credentials: { DawarichCredentials(url: "https://d", apiToken: "t") })
        fake.answer = PlaceVisitHistory(totalVisits: 3, totalDuration: 60, recentVisits: [])
        await store.load(request)
        #expect(fake.calls.map(\.query["recentLimit"]) == ["100"])
        #expect(store.visits(for: request)?.totalVisits == 3)

        fake.answer.totalVisits = 0
        await store.load(request)
        #expect(store.visits(for: request) == nil)

        fake.fails = true
        await store.load(request)
        #expect(store.visits(for: request) == nil && !store.isLoading)
    }

    @Test func sendsNothingWithoutARequestOrCredentials() async {
        let fake = FakeVisits()
        await PlaceVisitsStore(fetcher: fake, credentials: { DawarichCredentials(url: "https://d", apiToken: "t") }).load(nil)
        await PlaceVisitsStore(fetcher: fake, credentials: { nil }).load(request)
        #expect(fake.calls.isEmpty)
    }
}

/// A Timeline link opened on a cold start, before the integrations arrive.
@MainActor
struct TimelineGateTests {
    @Test func waitsForTheIntegrationsBeforeSayingThereIsNoTracker() {
        #expect(TimelineGate.of(hasAccess: true, integrationsSettled: false, locationHistoryActive: false) == .waiting)
        #expect(TimelineGate.of(hasAccess: true, integrationsSettled: true, locationHistoryActive: false) == .noIntegration)
        #expect(TimelineGate.of(hasAccess: true, integrationsSettled: false, locationHistoryActive: true) == .open)
    }

    @Test func locksWithoutTheSubscriptionWhateverTheIntegrations() {
        #expect(TimelineGate.of(hasAccess: false, integrationsSettled: false, locationHistoryActive: true) == .locked)
    }

    @Test func integrationsSettleOnTheServersAnswerEvenWhenItIsEmpty() {
        let store = IntegrationsStore(identity: IdentityStore())
        #expect(!store.isSettled)
        store.update([])
        #expect(store.isSettled)
        store.close()
        #expect(!store.isSettled)
    }

    @Test func integrationsSettleWhenTheServerCantBeAsked() {
        let store = IntegrationsStore(identity: IdentityStore())
        store.settle()
        #expect(store.isSettled)
    }
}

@MainActor
struct TimelineStopTargetTests {
    private let home = Bookmark(json: .object([
        "id": .string("bm-home"), "externalIds": .object(["osm": .string("way/42")]), "name": .string("Home"),
        "lat": .number(1), "lng": .number(2),
    ]))!

    private func stay(bookmarkId: String?) -> LocationHistoryStop {
        var stop = LocationHistoryStop(id: "s", coordinate: Coordinates(lat: 1, lng: 2), startTime: "t", endTime: "t", duration: 60)
        stop.bookmarkId = bookmarkId
        return stop
    }

    @Test func opensTheSavedPlaceAStayWasAt() {
        guard case .place(let place, let route) = TimelineStopTarget.resolve(stay(bookmarkId: "bm-home"), bookmark: { $0 == "bm-home" ? home : nil })
        else { Issue.record("expected the saved place"); return }
        #expect(route == .place(type: "way", id: "42"))
        #expect(place.name?.value == "Home")
    }

    @Test func centresTheMapOnAnyOtherStay() {
        guard case .point(let point) = TimelineStopTarget.resolve(stay(bookmarkId: nil), bookmark: { _ in home })
        else { Issue.record("expected the map"); return }
        #expect(point == Coordinates(lat: 1, lng: 2))
    }

    @Test func centresTheMapWhenTheSavedPlaceIsGone() {
        guard case .point = TimelineStopTarget.resolve(stay(bookmarkId: "bm-gone"), bookmark: { _ in nil })
        else { Issue.record("expected the map"); return }
    }
}
