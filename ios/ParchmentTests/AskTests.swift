import Foundation
import Testing
@testable import Parchment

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
        let events = SseParser.events([Data(#"{"type":"trip","from":{}}"#.utf8), Data("{nope".utf8), Data(#"{"type":"done"}"#.utf8)])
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
