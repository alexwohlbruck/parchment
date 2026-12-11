import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct AskSseTests {
    @Test func emitsEachPayloadIncludingFramesSplitAcrossReads() {
        var parser = SseParser()
        var payloads = parser.feed(Array("event: step\ndata: {\"type\":\"step\",\"id\":\"1\"}\n\nevent: ans".utf8))
        payloads += parser.feed(Array("wer\ndata: {\"type\":\"answer\"".utf8))
        payloads += parser.feed(Array(",\"text\":\"hi\"}\n\n".utf8))
        #expect(payloads.map { String(decoding: $0, as: UTF8.self) } == [#"{"type":"step","id":"1"}"#, #"{"type":"answer","text":"hi"}"#])
    }

    @Test func joinsMultiLineDataAndKeepsASplitCharacter() {
        var parser = SseParser()
        let bytes = Array("data: {\"type\":\"error\",\ndata: \"message\":\"café\"}\n\n".utf8)
        let cut = bytes.firstIndex(of: 0xC3)! + 1
        var payloads = parser.feed(bytes[..<cut])
        payloads += parser.feed(bytes[cut...])
        #expect(SseParser.events(payloads) == [.error(message: "café")])
    }

    @Test func skipsUnknownTypesAndBrokenJSON() {
        let events = SseParser.events([Data(#"{"type":"weather","at":{}}"#.utf8), Data(#"{"type":"trip","from":{}}"#.utf8), Data("{nope".utf8),
                                       Data(#"{"type":"done"}"#.utf8)])
        #expect(events == [.unknown, .done])
    }
}

struct AskTextTests {
    @Test func marksTheFirstMentionOfEachCitedPlaceLongestFirst() {
        #expect(AskText.splitMentions("Try Joe's Pizza, or Joe's Pizza Express nearby.", names: ["Joe's Pizza", "Joe's Pizza Express"]) == [
            .text("Try "), .mention("Joe's Pizza", index: 0), .text(", or "), .mention("Joe's Pizza Express", index: 1), .text(" nearby."),
        ])
        #expect(AskText.splitMentions("Nothing fits.", names: ["Cafe Lalo"]) == [.text("Nothing fits.")])
        #expect(AskText.splitMentions("Go to Ox now", names: ["Ox"]) == [.text("Go to Ox now")])
    }

    @Test func offersAskUnlessItIsNotSetUpOrTurnedOff() {
        #expect(AskText.isOffered(.system(quota: nil)))
        #expect(AskText.isOffered(.own))
        #expect(AskText.isOffered(.notPermitted))
        #expect(AskText.isOffered(.quotaExceeded(limit: 5, resetsAt: "2027-01-01T00:00:00Z")))
        #expect(!AskText.isOffered(.notConfigured))
        #expect(!AskText.isOffered(.turnedOff))
        #expect(!AskText.isOffered(nil))
    }

    @Test func namesTheUTCDayTheAllowanceRefills() {
        #expect(AskText.resetDay("2026-12-01T00:00:00.000Z", locale: Locale(identifier: "en_US")) == "December 1")
        #expect(AskText.resetDay("2027-01-01T00:00:00.000Z", locale: Locale(identifier: "es_ES")) == "1 de enero")
    }

    @Test func readsAFindOnTheWebQuestionBackAsItsPrompt() {
        #expect(AskText.turnQuestion("Lupa", skill: "find-on-web") == "Find \"Lupa\" on the web")
        #expect(AskText.turnQuestion("Lupa", skill: nil) == "Lupa")
    }

    @Test func decodesAccess() throws {
        let decode = { (json: String) in try JSONDecoder().decode(AskAccess.self, from: Data(json.utf8)) }
        #expect(try decode(#"{"allowed":true,"keySource":"own"}"#) == .own)
        #expect(try decode(#"{"allowed":true,"keySource":"system","quota":null}"#) == .system(quota: nil))
        #expect(try decode(#"{"allowed":false,"reason":"quota-exceeded","limit":5,"resetsAt":"x"}"#) == .quotaExceeded(limit: 5, resetsAt: "x"))
        #expect(try decode(#"{"allowed":false,"reason":"turned-off"}"#) == .turnedOff)
    }
}

struct AskReducerTests {
    private let now = Date(timeIntervalSince1970: 100)
    private func step(_ id: String, _ status: AskStep.Status) -> AskStep { AskStep(id: id, tool: "find_places", label: id, status: status) }
    private func place(_ id: String) -> Place { var place = Place(id: id); place.name = AttributedValue(value: id.uppercased(), sourceId: "osm"); return place }

    private var started: [AskExchange] {
        AskReducer.start([], question: "q", skill: nil, placeId: nil, point: nil, followUp: false, now: now)
    }

    @Test func replacesAStepWithTheSameId() {
        var exchanges = AskReducer.apply(.step(step("a", .running)), to: started, now: now)
        exchanges = AskReducer.apply(.step(step("a", .done)), to: exchanges, now: now)
        exchanges = AskReducer.apply(.step(step("b", .running)), to: exchanges, now: now)
        #expect(exchanges.last?.steps.map(\.status) == [.done, .running])
    }

    @Test func setsAndDropsDraftsAndTheAnswerClearsThem() {
        var exchanges = AskReducer.apply(.draft(id: "d1", place: place("web/1")), to: started, now: now)
        exchanges = AskReducer.apply(.draft(id: "d2", place: place("web/2")), to: exchanges, now: now)
        exchanges = AskReducer.apply(.draft(id: "d1", place: nil), to: exchanges, now: now)
        #expect(exchanges.last?.drafts.map(\.id) == ["d2"])
        exchanges = AskReducer.apply(.answer(text: "hi", places: [], browse: nil, followUps: ["more?"], sources: nil), to: exchanges, now: now)
        #expect(exchanges.last?.drafts.isEmpty == true)
        #expect(exchanges.last?.text == "hi")
    }

    @Test func finishesOnlyFromRunningAndAnErrorFails() {
        let failed = AskReducer.apply(.error(message: "boom"), to: started, now: now)
        #expect(failed.last?.status == .error && failed.last?.error == "boom")
        #expect(AskReducer.apply(.done, to: failed, now: now).last?.status == .error)
        #expect(AskReducer.apply(.done, to: started, now: now).last?.status == .done)
    }

    @Test func aFollowUpAppendsAndANewQuestionReplaces() {
        let followed = AskReducer.start(started, question: "next", skill: nil, placeId: nil, point: nil, followUp: true, now: now)
        #expect(followed.map(\.question) == ["q", "next"])
        #expect(AskReducer.start(followed, question: "new", skill: nil, placeId: nil, point: nil, followUp: false, now: now).map(\.question) == ["new"])
    }

    @Test func keepsTheLastTwelveTurnsOfFinishedExchanges() {
        var exchanges: [AskExchange] = []
        for index in 0..<8 {
            exchanges = AskReducer.start(exchanges, question: "q\(index)", skill: nil, placeId: nil, point: nil, followUp: true, now: now)
            exchanges = AskReducer.apply(.answer(text: "a\(index)", places: [AskCitation(place: place("osm/node/\(index)"), reason: "")],
                                                 browse: nil, followUps: nil, sources: nil), to: exchanges, now: now)
            exchanges = AskReducer.apply(.done, to: exchanges, now: now)
        }
        exchanges = AskReducer.start(exchanges, question: "running", skill: nil, placeId: nil, point: nil, followUp: true, now: now)
        let history = AskReducer.history(exchanges)
        #expect(history.count == 12)
        #expect(history.first?.content == "q2")
        #expect(history.last?.content == "a7\nOSM/NODE/7 (osm/node/7)")
    }
}

struct AskSearchMatchTests {
    @Test func aQuestionOpensAskOnlyWhenOffered() {
        let ask = QueryIntent(intent: .ask)
        #expect(SearchMatch.destination(results: [], match: nil, intent: ask, query: "quiet cafe", offerAsk: true)?.route == .ask(AskQuery(question: "quiet cafe")))
        #expect(SearchMatch.destination(results: [], match: nil, intent: ask, query: "quiet cafe", offerAsk: false) == nil)
    }
}

/// 19b: the reveal's words, and when a web lookup opens its one place by itself.
struct AskWebLookupTests {
    private func exchange(places: Int, tool: String = "find_place_on_web", status: AskExchange.Status = .done) -> AskExchange {
        var exchange = AskExchange(question: "Fixture Bakery", skill: AskText.findOnWebSkill, startedAt: .now)
        exchange.steps = [AskStep(id: "1", tool: tool, label: "Reading", status: .done)]
        exchange.places = (0..<places).map { AskCitation(place: Place(id: "web/\($0)"), reason: "") }
        exchange.status = status
        return exchange
    }

    @Test func revealsWordsThatJoinBackIntoTheText() {
        let text = "  Two quiet cafés,\nboth open late. "
        let words = AskText.revealWords(text)
        #expect(words.count == 6)
        #expect(words.joined() == text)
    }

    @Test func opensTheOnePlaceAWebLookupFound() {
        #expect(AskText.loneWebPlace(exchange(places: 1))?.id == "web/0")
        #expect(AskText.loneWebPlace(exchange(places: 2)) == nil)
        #expect(AskText.loneWebPlace(exchange(places: 1, tool: "find_places")) == nil)
        #expect(AskText.loneWebPlace(exchange(places: 1, status: .running)) == nil)
    }
}

/// 19c: `ask-trip.test.ts`'s `proposedTrip` and `endpointPlace`, and the 50 m current-location rule.
struct AskTripTests {
    private let base = Date(timeIntervalSince1970: 1_800_000_000)

    private func trip(_ id: String, rank: Int, _ legs: [(String, String?)]) -> TripOption {
        let segments = legs.enumerated().map { i, leg in
            var segment = TimelineSegment(id: "\(id)\(i)", legIndex: 0, mode: leg.0, vehicleType: leg.0, startTime: base.addingTimeInterval(Double(i) * 600),
                                          endTime: base.addingTimeInterval(Double(i + 1) * 600), duration: 600, distance: 1000)
            segment.lineName = leg.1
            return segment
        }
        return TripOption(id: id, mode: legs[0].0, vehicleType: legs[0].0, totalDuration: 600 * Double(legs.count), totalDistance: 0, segments: segments,
                          startTime: segments[0].startTime, endTime: segments.last!.endTime, isRecommended: rank == 1, rank: rank)
    }

    @Test func prefersTheSameLinesThenPlainTransitThenTheKind() {
        let bike = trip("bike", rank: 1, [("biking", nil)])
        let blue = trip("blue", rank: 2, [("walking", nil), ("transit", "Blue"), ("walking", nil)])
        let gold = trip("gold", rank: 3, [("walking", nil), ("transit", "Gold"), ("walking", nil)])
        #expect(AskTrips.proposedTrip([bike, blue, gold], kind: "transit", lines: ["Gold"])?.id == "gold")
        #expect(AskTrips.proposedTrip([bike, blue, gold], kind: "transit")?.id == "blue")
        #expect(AskTrips.proposedTrip([blue, bike], kind: "biking")?.id == "bike")
        #expect(AskTrips.proposedTrip([blue, gold], kind: "driving")?.id == "blue")
    }

    @Test func namesAnEndpointByItsPlaceOrItsPoint() {
        #expect(AskTrips.endpointPlace(AskEndpoint(lat: 35.2, lng: -80.8, name: "Airport", placeId: "osm/way/1")).externalIds == ["osm": "way/1"])
        let bare = AskTrips.endpointPlace(AskEndpoint(lat: 35.2, lng: -80.8))
        #expect(bare.id == "coords/35.2/-80.8")
        #expect(bare.name?.value == "35.2, -80.8")
    }

    @Test func usesTheCurrentLocationWithin50Metres() {
        let here = Waypoints.currentLocation(lat: 35.2, lng: -80.8)
        let near = AskTrips.waypoint(AskEndpoint(lat: 35.2003, lng: -80.8), currentLocation: here) { _ in nil }
        let far = AskTrips.waypoint(AskEndpoint(lat: 35.21, lng: -80.8), currentLocation: here) { _ in nil }
        #expect(Waypoints.isCurrentLocation(near))
        #expect(!Waypoints.isCurrentLocation(far))
    }

    @Test func givesStopsTheirStayAndTheEndItsArrival() {
        let proposed = AskTrip(from: AskEndpoint(lat: 35.2, lng: -80.8), to: AskEndpoint(lat: 35.3, lng: -80.9), kind: "biking",
                               stops: [AskEndpoint(lat: 35.25, lng: -80.85, name: "Cafe", minutes: 20)],
                               time: AskTripTime(mode: "arriveBy", at: "2026-12-08T17:00:00Z"))
        let stops = AskTrips.waypoints(proposed, currentLocation: nil) { _ in nil }
        #expect(stops.count == 3)
        #expect(stops[1].timeConstraint == WaypointTimeConstraint(mode: .departAfter, dwellTime: 20))
        #expect(stops[2].timeConstraint == WaypointTimeConstraint(mode: .arriveBy, time: "2026-12-08T17:00:00Z"))
    }

    @Test func decodesTheTripEvent() throws {
        let json = #"{"type":"trip","from":{"lat":1,"lng":2,"here":true},"to":{"lat":3,"lng":4,"name":"Park"},"kind":"transit","lines":["A"],"tripIndex":0}"#
        let event = try JSONDecoder().decode(AskEvent.self, from: Data(json.utf8))
        guard case .trip(let trip) = event else { Issue.record("not a trip"); return }
        #expect(trip.from.here == true)
        #expect(trip.lines == ["A"])
        #expect(trip.tripIndex == 0)
    }
}

/// 19d: `ask-threads.test.ts` (`savedThread`, `isThreadExpired`, `threadGroups`) and the usage meter.
struct AskThreadsTests {
    private let now = Date(timeIntervalSince1970: 1_800_000_000)

    private func exchange(_ question: String, status: AskExchange.Status = .done, trip: Bool = false) -> AskExchange {
        var exchange = AskExchange(question: question, startedAt: now)
        exchange.text = "Answer to \(question)"
        var place = Place(id: "osm/node/1")
        place.name = AttributedValue(value: "Cafe", sourceId: "osm")
        place.photos = [AttributedValue(value: PlacePhoto(url: "https://p", sourceId: "x"), sourceId: "x")]
        exchange.places = [AskCitation(place: place, reason: "Quiet")]
        exchange.status = status
        if trip {
            exchange.trip = AskTrip(from: AskEndpoint(lat: 1, lng: 2), to: AskEndpoint(lat: 3, lng: 4), kind: "transit", plan: .object(["trips": .array([])]))
        }
        return exchange
    }

    private func thread(_ id: String, at: Date) -> AskThread {
        AskThread(row: ["id": .string(id), "title": .string(id), "at": .number(at.timeIntervalSince1970 * 1000), "exchanges": .array([])])
    }

    @Test func keepsOnlyAnsweredExchangesCompactedAndTripEnds() throws {
        let saved = try #require(AskThreads.savedThread(id: "t", createdAt: now, exchanges: [exchange("one", trip: true), exchange("two", status: .error)], now: now))
        #expect(saved.title == "one")
        #expect(saved.row["exchanges"]?.arrayValue?.count == 1)
        let first = try #require(saved.row["exchanges"]?.arrayValue?.first)
        #expect(first["places"]?.arrayValue?.first?["place"]?["photos"]?.arrayValue?.isEmpty ?? true)
        #expect(first["trip"]?["plan"] == nil)
        #expect(first["plan"] == .null)
        let restored = try #require(saved.exchanges.first)
        #expect(restored.question == "one")
        #expect(restored.places.first?.place.name?.value == "Cafe")
        #expect(restored.trip?.kind == "transit")
        #expect(AskThreads.savedThread(id: "t", createdAt: now, exchanges: [exchange("x", status: .running)], now: now) == nil)
    }

    @Test func expiresAfterTheChosenDaysAndNeverAtZero() {
        let old = thread("a", at: now.addingTimeInterval(-2 * 86_400))
        #expect(AskThreads.isExpired(old, keepDays: 1, now: now))
        #expect(!AskThreads.isExpired(old, keepDays: 7, now: now))
        #expect(!AskThreads.isExpired(old, keepDays: 0, now: now))
    }

    @Test func groupsByLocalDayNewestFirst() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "America/New_York")!
        let today = calendar.startOfDay(for: now)
        let threads = [thread("older", at: today.addingTimeInterval(-40 * 86_400)), thread("today", at: today.addingTimeInterval(60)),
                       thread("yesterday", at: today.addingTimeInterval(-3600)), thread("week", at: today.addingTimeInterval(-3 * 86_400)),
                       thread("month", at: today.addingTimeInterval(-20 * 86_400))]
        let groups = AskThreads.groups(threads, now: now, calendar: calendar)
        #expect(groups.map(\.group) == [.today, .yesterday, .week, .month, .older])
        #expect(groups.map { $0.threads.map(\.id) } == [["today"], ["yesterday"], ["week"], ["month"], ["older"]])
    }

    @Test func readsUsageOnlyWithALimitOrPastIt() {
        #expect(AskText.usage(.system(quota: AskQuota(used: 45, limit: 50, remaining: 5, resetsAt: "x")))?.isNearLimit == true)
        #expect(AskText.usage(.system(quota: AskQuota(used: 1, limit: 0, remaining: 0, resetsAt: "x"))) == nil)
        #expect(AskText.usage(.own) == nil)
        #expect(AskText.usage(.quotaExceeded(limit: 5, resetsAt: "x"))?.used == 5)
    }

    @Test func readsPreferencesWithDefaults() {
        let read = AskPreferences(json: .object(["suggest": .bool(false), "keepDays": .number(3)]))
        #expect(!read.suggest)
        #expect(read.enabled)
        #expect(read.keepDays == 30)
    }
}

/// 19e: `openrouter-pkce.test.ts`, and reading the callback.
struct OpenRouterPkceTests {
    @Test func matchesTheRfc7636Example() {
        #expect(OpenRouterPkce.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk") == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
    }

    @Test func asksForAnS256CodeBoundToOurState() throws {
        let url = OpenRouterPkce.authorizeURL(callback: URL(string: "https://app.test/cb")!, challenge: "c", state: "s")
        let items = try #require(URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems)
        #expect(Dictionary(uniqueKeysWithValues: items.map { ($0.name, $0.value ?? "") }) == [
            "callback_url": "https://app.test/cb", "code_challenge": "c", "code_challenge_method": "S256", "state": "s", "key_label": "Parchment",
        ])
    }

    @Test func makesUrlSafeTokens() {
        #expect(OpenRouterPkce.randomToken().wholeMatch(of: /[A-Za-z0-9_-]{43}/) != nil)
    }

    @Test func takesTheCodeOnlyWithOurState() {
        let callback = URL(string: "https://map.parchment.app/connect/openrouter?code=abc&state=s")!
        #expect(OpenRouterPkce.code(from: callback, state: "s") == "abc")
        #expect(OpenRouterPkce.code(from: callback, state: "tampered") == nil)
        #expect(OpenRouterPkce.code(from: URL(string: "https://map.parchment.app/connect/openrouter?state=s")!, state: "s") == nil)
    }

    @Test func isOfferedOnlyOnTheHostedServer() {
        #expect(OpenRouterConnectService.isOffered(server: ServerPreset.production.url))
        #expect(!OpenRouterConnectService.isOffered(server: URL(string: "https://maps.example.org")!))
    }
}
