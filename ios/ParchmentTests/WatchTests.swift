import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

private let server = URL(string: "https://api.parchment.app")!
private let here = Coordinates(lat: 40.7527, lng: -73.9772)

private func context(favourites: Int = 0, friends: Int = 0, recents: Int = 0) -> WatchContext {
    WatchContext(
        account: .init(handle: "magellan@parchment.app", server: server),
        settings: .init(units: .metric, language: "en-US", mode: "transit"),
        favourites: (0..<favourites).map {
            .init(id: "p\($0)", kind: .saved, name: "A place with a fairly long name \($0)", subtitle: "123 Some Street, Some City",
                  coordinates: here, path: "/place/coords/40.7527/-73.9772")
        },
        recents: (0..<recents).map { .init(kind: .place, title: "Recent \($0)", coordinates: here) },
        friends: (0..<friends).map {
            .init(handle: "friend\($0)@parchment.app", name: "Friend \($0)", coordinates: here, accuracy: 12, updatedAt: Date(timeIntervalSince1970: 1_800_000_000),
                  place: "Midtown Manhattan", battery: 0.5)
        },
        sentAt: Date(timeIntervalSince1970: 1_800_000_000)
    )
}

private func guidance(cue: WatchGuidanceState.Cue? = nil, sentAt: Date = .now, muted: Bool = false) -> WatchGuidanceState {
    WatchGuidanceState(active: true, mode: "walking", destination: "Work", status: "navigating", road: "Park Ave", distance: "500 ft",
                       maneuver: "right", arrival: sentAt.addingTimeInterval(600), remaining: "10 min", progress: 0.4, muted: muted, cue: cue,
                       sentAt: sentAt)
}

struct WatchMessageTests {
    @Test func everyKindSurvivesTheTrip() throws {
        let messages: [WatchMessage] = [
            .hello(WatchHello(deviceId: "d", model: "Watch7,1", appVersion: "1.0")),
            .session(WatchSession(server: server, token: "t", sessionId: "s", handle: "h", deviceId: "d")),
            .signOut,
            .context(context(favourites: 2, friends: 1, recents: 1)),
            .guidance(guidance(cue: .init(kind: .now, turn: .left, id: "1:now"), sentAt: Date(timeIntervalSince1970: 1_800_000_000))),
            .command(.startGuidance(destination: WatchDestination(name: "Work", coordinates: here), mode: "transit")),
            .command(.setMuted(true)),
            .reply(.error(.needsPhone)),
        ]
        for message in messages {
            #expect(WatchMessage(try message.encoded()) == message)
        }
    }

    @Test func unknownKindsAndBrokenPayloadsAreIgnored() {
        #expect(WatchMessage(["kind": "hologram"]) == nil)
        #expect(WatchMessage(["kind": "context", "payload": Data("{}".utf8)]) == nil)
        #expect(WatchMessage([:]) == nil)
    }

    @Test func aNewerContextIsRecognisedBeforeDecoding() throws {
        let message: [String: Any] = ["kind": "context", "payload": Data(#"{"version":2,"somethingNew":true}"#.utf8)]
        #expect(WatchMessage.contextVersion(message) == 2)
        #expect(WatchMessage(message) == nil)
        #expect(WatchMessage.contextVersion(try WatchMessage.context(context()).encoded()) == WatchContext.version)
    }
}

struct WatchContextTests {
    @Test func thirtyFavouritesAndTwentyFriendsFitTheBudget() {
        let trimmed = WatchContextTrim.trimmed(context(favourites: 30, friends: 20, recents: 15))
        #expect(WatchMessage.payloadSize(trimmed) <= WatchContextTrim.budget)
        #expect(trimmed.favourites.count == 24)
        #expect(trimmed.friends.count == 12)
        #expect(trimmed.recents.count == 10)
    }

    @Test func overBudgetDropsFriendsFirstThenFavouritesThenRecents() {
        let full = context(favourites: 5, friends: 5, recents: 5)
        let withoutFriends = WatchMessage.payloadSize(WatchContext(account: full.account, settings: full.settings, favourites: full.favourites,
                                                                   recents: full.recents, sentAt: full.sentAt))
        let trimmed = WatchContextTrim.trimmed(full, budget: withoutFriends)
        #expect(trimmed.friends.isEmpty)
        #expect(trimmed.favourites.count == 5)
        #expect(trimmed.recents.count == 5)

        let tighter = WatchContextTrim.trimmed(full, budget: withoutFriends - 200)
        #expect(tighter.friends.isEmpty)
        #expect(tighter.favourites.count < 5)
        #expect(tighter.recents.count == 5)
    }

    @Test func modeIsTheLastTakenThereElseDirectionsElseWalking() {
        var context = context()
        let work = Coordinates(lat: 40.7484, lng: -73.9857)
        context.tripMemory.record(destination: work, mode: "cycling", lines: [], at: .now)
        #expect(context.mode(to: work) == "biking")
        #expect(context.mode(to: here) == "transit")
        context.settings.mode = nil
        #expect(context.mode(to: here) == "walking")
        #expect(WatchModes.normalized("rideshare") == "walking")
    }
}

struct WatchContextBuilderTests {
    private let snapshot = PlatformSnapshot(
        server: server, userId: "u", units: .imperial, mode: "walking",
        frequents: [.init(id: "home", type: "home", name: "Home", coordinates: here, path: "/place/home")],
        places: [
            .init(id: "home", name: "Home", coordinates: here, path: "/place/home"),
            .init(id: "cafe", name: "Joe Coffee", address: "131 W 21st St", coordinates: here, path: "/place/cafe", collections: ["Coffee"]),
            .init(id: "park", name: "Bryant Park", coordinates: here, path: "/place/park", collections: ["Parks"]),
        ],
        stops: [.init(id: "gct", name: "Grand Central", coordinates: here, path: "/place/gct")]
    )

    private func inputs() -> WatchContextBuilder.Inputs {
        WatchContextBuilder.Inputs(
            snapshot: snapshot, handle: "magellan@parchment.app", displayName: "Ferdinand", language: "en-US",
            recents: [
                RecentPlaceEntry(["id": .string("node/1"), "title": .string("Russ & Daughters"), "lat": .number(40.72), "lng": .number(-73.98),
                                  "at": .number(1)]),
                RecentPlaceEntry(["id": .string("transit-route/mta:4"), "title": .string("4"), "lat": .number(40.7), "lng": .number(-73.9),
                                  "at": .number(2)]),
            ]
        )
    }

    @Test func placesComeFromTheSnapshotWithFrequentsOnlyOnce() {
        let context = WatchContextBuilder.make(inputs())
        #expect(context.frequents.map(\.kind) == [.home])
        #expect(context.favourites.map(\.id) == ["cafe", "park"])
        #expect(context.favourites[0].subtitle == "131 W 21st St")
        #expect(context.favourites[1].subtitle == "Parks")
        #expect(context.savedStops.map(\.name) == ["Grand Central"])
        #expect(context.settings.units == .imperial)
        #expect(context.account.server == server)
    }

    @Test func recentsKeepPlacesButNotLines() {
        #expect(WatchContextBuilder.make(inputs()).recents.map(\.title) == ["Russ & Daughters"])
    }

    @Test func carriesNoKeyMaterial() throws {
        let json = String(decoding: try JSONEncoder().encode(WatchContextBuilder.make(inputs())), as: UTF8.self).lowercased()
        for word in ["seed", "secret", "cipher", "privatekey", "token", "pin"] {
            #expect(!json.contains("\"\(word)"), "\(word)")
        }
    }
}

struct WatchCueTests {
    @Test func eachCuePlaysOnceAndOnlyWhileFresh() {
        var ledger = WatchCueLedger()
        let now = Date.now
        let turn = guidance(cue: .init(kind: .now, turn: .left, id: "a"), sentAt: now)
        #expect(ledger.haptic(for: turn, now: now) == .navigationLeftTurn)
        #expect(ledger.haptic(for: turn, now: now) == nil)

        let late = guidance(cue: .init(kind: .prepare, id: "b"), sentAt: now.addingTimeInterval(-11))
        #expect(ledger.haptic(for: late, now: now) == nil)

        let muted = guidance(cue: .init(kind: .now, turn: .right, id: "c"), sentAt: now, muted: true)
        #expect(ledger.haptic(for: muted, now: now) == nil)
        let switchedOff = guidance(cue: .init(kind: .now, turn: .right, id: "d"), sentAt: now)
        #expect(ledger.haptic(for: switchedOff, now: now, enabled: false) == nil)
        #expect(ledger.haptic(for: guidance(), now: now) == nil)
    }

    @Test func turnsAndStagesMapToTheirTaps() {
        func tap(_ kind: WatchGuidanceState.Cue.Kind, _ turn: WatchGuidanceState.Cue.Turn = .other) -> WatchHaptic? {
            WatchHaptic(.init(kind: kind, turn: turn, id: ""))
        }
        #expect(tap(.prepare, .left) == .navigationGenericManeuver)
        #expect(tap(.now, .left) == .navigationLeftTurn)
        #expect(tap(.now, .right) == .navigationRightTurn)
        #expect(tap(.now, .uturn) == .navigationGenericManeuver)
        #expect(tap(.getOff) == .notification)
        #expect(tap(.arrive) == .success)
        #expect(tap(.reroute) == nil)
    }

    @Test func announcementsBecomeCuesAtPrepareAndNow() throws {
        let route = NavRoute([GuidanceFixtures.cityDrive()])
        let right = try #require(route.steps.first { $0.instruction.kind == .right })
        let prepare = WatchCues.cue(.maneuver(ManeuverPrompt(phase: .approach, step: right, distance: 300)))
        let now = WatchCues.cue(.maneuver(ManeuverPrompt(phase: .now, step: right, distance: 20)))
        #expect(prepare?.kind == .prepare)
        #expect(now?.kind == .now)
        #expect(now?.turn == .right)
        #expect(prepare?.id != now?.id)
        #expect(WatchCues.cue(.maneuver(ManeuverPrompt(phase: .continue, step: right, distance: 0))) == nil)
        #expect(WatchCues.cue(.arrived(side: nil))?.kind == .arrive)
        #expect(WatchCues.cue(.reroute)?.kind == .reroute)
        #expect(WatchCues.turn(.keepLeft) == .left)
        #expect(WatchCues.turn(.sharpRight) == .right)
        #expect(WatchCues.turn(.roundabout) == .other)
    }
}

struct WatchGuidanceDisplayTests {
    @Test func directionsStayAvailableAcrossTakeoverAndEnd() {
        let phone = guidance()
        var watch = phone
        watch.distance = "40 m"
        let ended = WatchGuidanceState.ended(at: .now)
        #expect(WatchGuidanceDisplay.current(local: nil, mirrored: phone) == phone)
        #expect(WatchGuidanceDisplay.current(local: watch, mirrored: phone) == watch)
        #expect(WatchGuidanceDisplay.current(local: watch, mirrored: nil) == watch)
        #expect(WatchGuidanceDisplay.current(local: watch, mirrored: ended) == watch)
        #expect(WatchGuidanceDisplay.current(local: nil, mirrored: ended) == nil)
        #expect(WatchGuidanceDisplay.current(local: nil, mirrored: nil) == nil)
    }

    @Test func cardFollowsTheStage() {
        var state = guidance()
        #expect(WatchGuidanceDisplay.card(state) == .turn)
        let line = ActivityLine(name: "4", color: "00933C")
        state.transit = .init(stage: .walkToStop, line: line)
        #expect(WatchGuidanceDisplay.card(state) == .turn)
        state.transit = .init(stage: .riding, line: line, stopsLeft: 3)
        #expect(WatchGuidanceDisplay.card(state) == .transit(state.transit!))
        state.status = "arrived"
        #expect(WatchGuidanceDisplay.card(state) == .arrived)
    }

    @Test func staleAfterNinetySecondsWithoutAState() {
        let state = guidance()
        let received = Date.now
        #expect(!WatchGuidanceDisplay.isStale(state, receivedAt: received, now: received.addingTimeInterval(89)))
        #expect(WatchGuidanceDisplay.isStale(state, receivedAt: received, now: received.addingTimeInterval(91)))
        #expect(!WatchGuidanceDisplay.isStale(.ended(at: received), receivedAt: received, now: received.addingTimeInterval(200)))
    }

    @Test func reroutingTakesTheRoadLineAndHeadlineFillsAnEmptyDistance() {
        var state = guidance()
        #expect(WatchGuidanceDisplay.road(state) == "Park Ave")
        #expect(WatchGuidanceDisplay.spoken(state) == "500 ft, Park Ave")
        state.status = "rerouting"
        #expect(WatchGuidanceDisplay.road(state) == t("guidance.banner.rerouting"))
        state.distance = ""
        state.headline = "Waiting for location"
        #expect(WatchGuidanceDisplay.title(state) == "Waiting for location")
    }
}

struct WatchTravelTimeTests {
    private let now = Date(timeIntervalSince1970: 1_800_000_000)

    @Test func leaveByWinsWithinTheHourThenTheEstimate() {
        #expect(WatchTravelTime.make(estimate: 720, leave: now.addingTimeInterval(360), mode: "transit", loaded: true, online: true, now: now)
            == .leaveIn(360, mode: "transit"))
        #expect(WatchTravelTime.make(estimate: 720, leave: now.addingTimeInterval(7200), mode: "transit", loaded: true, online: true, now: now)
            == .duration(720, mode: "transit"))
        #expect(WatchTravelTime.make(estimate: nil, leave: nil, mode: "walking", loaded: false, online: true, now: now) == .loading)
        #expect(WatchTravelTime.make(estimate: nil, leave: nil, mode: "walking", loaded: true, online: true, now: now) == .none)
        #expect(WatchTravelTime.make(estimate: nil, leave: nil, mode: "walking", loaded: true, online: false, now: now) == .offline)
    }

    @Test func textAndSpokenRow() {
        #expect(WatchTravelTime.offline.text == t("watch.offline.times"))
        #expect(WatchTravelTime.none.text == nil)
        #expect(WatchTravelTime.none.spoken(name: "Home") == "Home")
        let time = WatchTravelTime.duration(720, mode: "walking")
        #expect(time.spoken(name: "Home") == "Home, \(DurationFormat.long(720))")
    }
}

struct DeviceCodePollingTests {
    @Test func followsRFC8628() {
        #expect(DeviceCodePolling.next(status: 428, interval: 5) == (.wait(5), 5))
        #expect(DeviceCodePolling.next(status: 429, interval: 5) == (.wait(10), 10))
        #expect(DeviceCodePolling.next(status: 429, interval: 10) == (.wait(15), 15))
        #expect(DeviceCodePolling.next(status: 200, interval: 5).step == .approved)
        #expect(DeviceCodePolling.next(status: 410, interval: 5).step == .expired)
        #expect(DeviceCodePolling.next(status: 403, interval: 5).step == .denied)
        #expect(DeviceCodePolling.next(status: 500, interval: 5).step == .failed)
    }

    @Test func codeReadsInTwoGroups() {
        #expect(DeviceCodeGrant(deviceCode: "x", userCode: "ABCDEF", verificationUri: "", interval: 5, expiresIn: 600).grouped == "ABC DEF")
    }
}

struct WatchServiceTests {
    @Test func companionSessionIsAskedForThisWatch() async throws {
        let sent = Captured()
        let (api, _) = StubServer.client { request in
            sent.path = request.url?.path()
            sent.body = request.bodyData
            return .init(status: 201, json: #"{"token":"watch-token","expiresAt":"2027-01-10T00:00:00.000Z","sessionId":"s1"}"#)
        }
        let hello = WatchHello(deviceId: "watch-1", model: "Watch7,1", appVersion: "1.0")
        let session = try await WatchSessionService(api: api).create(for: hello, server: server, handle: "magellan@parchment.app")
        #expect(session.token == "watch-token")
        #expect(session.sessionId == "s1")
        #expect(session.deviceId == "watch-1")
        #expect(session.expiresAt != nil)
        #expect(sent.path == "/auth/sessions/companion")
        let body = try JSONSerialization.jsonObject(with: sent.body) as? [String: String]
        #expect(body == ["deviceId": "watch-1", "platform": "watchos", "model": "Watch7,1", "appVersion": "1.0"])
    }

    @Test func estimateIsTheModesSeconds() async throws {
        let (api, _) = StubServer.client { _ in .init(json: #"{"estimates":{"walking":720}}"#) }
        #expect(try await WatchEstimatesService.seconds(from: here, to: here, mode: "walking", api: api) == 720)
        let (none, _) = StubServer.client { _ in .init(json: #"{"estimates":{"walking":null}}"#) }
        #expect(try await WatchEstimatesService.seconds(from: here, to: here, mode: "walking", api: none) == nil)
    }

    @Test func routeIsTheFirstToArriveWithItsTurns() async throws {
        let plan = #"""
        {"trips":[
          {"trip":{"earliestStartTime":"2027-01-01T09:00:00Z","latestEndTime":"2027-01-01T09:30:00Z","segments":[{"mode":"walking","instructions":[]}]}},
          {"trip":{"earliestStartTime":"2027-01-01T09:00:00Z","latestEndTime":"2027-01-01T09:14:00Z","segments":[{"mode":"walking","instructions":[
            {"type":"depart","text":"Head west on E 42nd St","distance":160},
            {"type":"turn","modifier":"right","text":"Turn right onto Park Ave","distance":420},
            {"type":"destination","text":"Arrive at Work","distance":0}]}]}}
        ]}
        """#
        let (api, _) = StubServer.client { _ in .init(json: plan) }
        let routes = try await WatchRouteService.routes(from: here, to: WatchDestination(name: "Work", coordinates: here), mode: "walking", api: api)
        let durations = routes.map(\.plan.duration)
        let expected: [TimeInterval] = [14 * 60.0, 30 * 60.0]
        #expect(durations == expected)
        let route = try #require(routes.first)
        #expect(route.steps.map(\.maneuver) == ["straight", "right", "arrive"])
        #expect(route.steps[1].text == "Turn right onto Park Ave")
        #expect(route.steps[1].distance == 420)
    }

    @Test func noTripsIsNoRoute() async throws {
        let (api, _) = StubServer.client { _ in .init(json: #"{"trips":[]}"#) }
        #expect(try await WatchRouteService.routes(from: here, to: WatchDestination(name: "Work", coordinates: here), mode: "walking", api: api).isEmpty)
    }
}

private nonisolated final class Captured: @unchecked Sendable {
    var path: String?
    var body = Data()
}
