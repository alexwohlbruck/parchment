import Foundation
import Testing
import UIKit
@testable import Parchment
import ParchmentKit

struct RealtimeLibTests {
    @Test func backoffDoublesFromHalfASecondToThirty() {
        #expect((0...7).map { Backoff.delayMs(attempt: $0, random: 0.5) } == [500, 1000, 2000, 4000, 8000, 16000, 30000, 30000])
    }

    @Test func backoffJittersTenPercentEitherWay() {
        #expect(Backoff.delayMs(attempt: 3, random: 0) == 3600)
        #expect(Backoff.delayMs(attempt: 3, random: 0.999_999) == 4400)
        #expect(Backoff.delayMs(attempt: 20, random: 0.999_999) == 33000)
    }

    @Test(arguments: [
        ("https://api.parchment.app", "abc", "wss://api.parchment.app/realtime?ticket=abc"),
        ("http://localhost:5000/", "abc", "ws://localhost:5000/realtime?ticket=abc"),
        ("https://example.com/api", "a+b/c=", "wss://example.com/api/realtime?ticket=a%2Bb%2Fc%3D"),
    ])
    func buildsTheSocketURL(server: String, ticket: String, url: String) {
        #expect(RealtimeURL.build(server: server, ticket: ticket)?.absoluteString == url)
    }

    @Test func parsesFramesAndIgnoresTheRest() {
        let full = RealtimeFrame.parse(#"{"id":"evt_1","event":"integration:updated","timestamp":"2026-01-01T00:00:00Z","payload":{"integrationId":"x"}}"#)
        #expect(full?.id == "evt_1")
        #expect(full?.payload["integrationId"] == .string("x"))
        let bare = RealtimeFrame.parse(#"{"event":"transit:vehicles","payload":{"vehicles":[]}}"#)
        #expect(bare?.id == nil && bare?.timestamp == nil && bare?.event == "transit:vehicles")
        #expect(RealtimeFrame.parse("not json") == nil)
        #expect(RealtimeFrame.parse(#"{"payload":{}}"#) == nil)
        #expect(RealtimeFrame.parse("[1]") == nil)
    }
}

@MainActor
struct RealtimeEventsTests {
    private struct Boom: Error {}

    @Test func routesAnEventToItsHandler() {
        let events = RealtimeEvents()
        var received: JSONValue?
        events.register("a", ["e:1": { received = $0 }])
        events.dispatch("e:1", .object(["hello": .string("world")]))
        #expect(received == .object(["hello": .string("world")]))
    }

    @Test func routesTheSameEventToEveryOwnerInOrder() {
        let events = RealtimeEvents()
        var order: [String] = []
        events.register("a", ["shared": { _ in order.append("a") }])
        events.register("b", ["shared": { _ in order.append("b") }])
        events.dispatch("shared", .number(42))
        #expect(order == ["a", "b"])
    }

    @Test func unknownEventsDoNothing() {
        RealtimeEvents().dispatch("nothing:here", .object([:]))
    }

    @Test func reRegisteringReplacesTheOwnersMap() {
        let events = RealtimeEvents()
        var calls: [String] = []
        events.register("o", ["e": { _ in calls.append("first") }])
        events.register("other", [:])
        events.register("o", ["e": { _ in calls.append("second") }])
        events.dispatch("e", .null)
        #expect(calls == ["second"])
        #expect(events.registeredOwners == ["o", "other"])
    }

    @Test func aThrowingHandlerDoesntBlockOthers() {
        let events = RealtimeEvents()
        var reached = false
        events.register("bad", ["e": { _ in throw Boom() }])
        events.register("good", ["e": { _ in reached = true }])
        events.dispatch("e", .null)
        #expect(reached)
    }

    @Test func unregisterRemovesTheOwner() {
        let events = RealtimeEvents()
        var calls = 0
        events.register("admin-users-table", ["user:profile-updated": { _ in calls += 1 }])
        events.unregister("admin-users-table")
        events.dispatch("user:profile-updated", .null)
        #expect(calls == 0)
        #expect(events.registeredOwners.isEmpty)
    }
}

/// The connection state machine, under a fake transport, clock and background.
@MainActor
struct RealtimeServiceTests {
    final class FakeSocket: RealtimeSocket {
        let url: URL
        let events: RealtimeSocketEvents
        var sent: [String] = []
        var pings: [@MainActor @Sendable (Error?) -> Void] = []
        var closed: (code: Int, reason: String)?

        init(url: URL, events: RealtimeSocketEvents) {
            self.url = url
            self.events = events
        }

        func send(_ text: String) { sent.append(text) }
        func sendPing(_ pong: @escaping @MainActor @Sendable (Error?) -> Void) { pings.append(pong) }
        func close(code: Int, reason: String) { closed = (code, reason) }
    }

    final class FakeTransport: RealtimeTransport {
        var sockets: [FakeSocket] = []
        func connect(_ url: URL, events: RealtimeSocketEvents) -> RealtimeSocket {
            let socket = FakeSocket(url: url, events: events)
            sockets.append(socket)
            return socket
        }
    }

    final class FakeClock: RealtimeClock {
        struct Timer { var seconds: TimeInterval; var action: () -> Void; var cancelled: Bool }
        var timers: [Timer] = []

        func schedule(after seconds: TimeInterval, _ action: @escaping () -> Void) -> Subscription {
            let index = timers.count
            timers.append(Timer(seconds: seconds, action: action, cancelled: false))
            return Subscription { [weak self] in self?.timers[index].cancelled = true }
        }

        var pending: [TimeInterval] { timers.filter { !$0.cancelled }.map(\.seconds) }

        /// Fires the oldest live timer that waits this long.
        func fire(_ seconds: TimeInterval) {
            guard let index = timers.firstIndex(where: { !$0.cancelled && $0.seconds == seconds }) else {
                Issue.record("no \(seconds) s timer")
                return
            }
            timers[index].cancelled = true
            timers[index].action()
        }
    }

    final class FakeBackground: BackgroundTasks {
        var begun = 0, ended = 0
        var expire: (@MainActor @Sendable () -> Void)?
        func begin(_ name: String, expiration: @escaping @MainActor @Sendable () -> Void) -> UIBackgroundTaskIdentifier {
            begun += 1
            expire = expiration
            return UIBackgroundTaskIdentifier(rawValue: begun)
        }
        func end(_ id: UIBackgroundTaskIdentifier) { ended += 1 }
    }

    let server = URL(string: "https://api.parchment.app")!
    let transport = FakeTransport()
    let clock = FakeClock()
    let background = FakeBackground()
    let events = RealtimeEvents()

    private func service(offline: @escaping () -> Bool = { false },
                         mint: @escaping (URL) async throws -> String = { _ in "t" }) -> RealtimeService {
        RealtimeService(events: events, transport: transport, mintTicket: mint, isOffline: offline, clock: clock,
                        random: { 0.5 }, backgroundTasks: background)
    }

    private func reconnects() -> () -> Int {
        var count = 0
        events.register("catch-up", [RealtimeEvents.reconnected: { _ in count += 1 }])
        return { count }
    }

    @Test func mintsATicketThenOpens() async {
        var minted = 0
        let realtime = service(mint: { _ in minted += 1; return "a+b/c=" })
        realtime.connect(server: server)
        realtime.connect(server: server)
        #expect(realtime.connectionState == .connecting)
        await settle()
        #expect(minted == 1)
        #expect(transport.sockets.map(\.url.absoluteString) == ["wss://api.parchment.app/realtime?ticket=a%2Bb%2Fc%3D"])
        transport.sockets[0].events.onOpen()
        #expect(realtime.connectionState == .open)
    }

    @Test func dispatchesInboundFrames() async {
        let realtime = service()
        var payloads: [JSONValue] = []
        events.register("integrations", ["integration:updated": { payloads.append($0) }])
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()
        transport.sockets[0].events.onText(#"{"event":"integration:updated","payload":{"integrationId":"x"}}"#)
        transport.sockets[0].events.onText("garbage")
        #expect(payloads == [.object(["integrationId": .string("x")])])
    }

    @Test func aTicketThatArrivesAfterDisconnectIsDropped() async {
        var release: CheckedContinuation<String, Never>?
        let realtime = service(mint: { _ in await withCheckedContinuation { release = $0 } })
        realtime.connect(server: server)
        await settle()
        realtime.disconnect()
        release?.resume(returning: "late")
        await settle()
        #expect(transport.sockets.isEmpty)
        #expect(realtime.connectionState == .idle)
    }

    @Test func reconnectedFiresOnlyAfterTheFirstOpen() async {
        let realtime = service()
        let count = reconnects()
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()
        #expect(count() == 0)

        transport.sockets[0].events.onClose(1011)
        #expect(realtime.connectionState == .closed)
        clock.fire(0.5)
        await settle()
        transport.sockets[1].events.onOpen()
        #expect(count() == 1)
        #expect(realtime.reconnectAttempts == 0)
    }

    @Test func closesBackOffWithGrowingDelays() async {
        let realtime = service()
        realtime.connect(server: server)
        await settle()
        var delays: [TimeInterval] = []
        for attempt in 0..<5 {
            transport.sockets[attempt].events.onClose(1011)
            delays.append(clock.pending.last!)
            clock.fire(delays.last!)
            await settle()
        }
        #expect(delays == [0.5, 1, 2, 4, 8])
        #expect(realtime.reconnectAttempts == 5)
    }

    @Test func aFailedMintBacksOff() async {
        struct Rejected: Error {}
        let realtime = service(mint: { _ in throw Rejected() })
        realtime.connect(server: server)
        await settle()
        #expect(realtime.connectionState == .closed)
        #expect(clock.pending == [0.5])
    }

    @Test func noReconnectIsScheduledWhileOfflineAndNetworkBackOpensAtOnce() async {
        var offline = false
        let realtime = service(offline: { offline })
        let count = reconnects()
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()
        offline = true
        transport.sockets[0].events.onClose(1006)
        #expect(clock.pending.isEmpty)

        offline = false
        realtime.networkReturned()
        await settle()
        transport.sockets[1].events.onOpen()
        #expect(count() == 1)
        #expect(realtime.reconnectAttempts == 0)
    }

    @Test func suspendKeepsHistoryAndDisconnectResetsIt() async {
        let realtime = service()
        let count = reconnects()
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()

        realtime.enterBackground()
        clock.fire(RealtimeService.backgroundGrace)
        #expect(transport.sockets[0].closed?.code == 1000)
        #expect(transport.sockets[0].closed?.reason == "background")
        #expect(realtime.haveConnectedBefore)
        #expect(background.ended == 1)

        realtime.enterForeground()
        await settle()
        transport.sockets[1].events.onOpen()
        #expect(count() == 1)

        realtime.disconnect()
        #expect(transport.sockets[1].closed?.reason == "client disconnect")
        #expect(!realtime.haveConnectedBefore)
        #expect(realtime.connectionState == .idle)
    }

    @Test func comingBackWithinTheGraceKeepsTheSocket() async {
        let realtime = service()
        let count = reconnects()
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()
        realtime.enterBackground()
        realtime.enterForeground()
        #expect(transport.sockets[0].closed == nil)
        #expect(!clock.pending.contains(RealtimeService.backgroundGrace))
        #expect(count() == 0)
        #expect(background.ended == 1)
    }

    @Test func theBackgroundAssertionExpiringSuspendsEarly() async {
        let realtime = service()
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()
        realtime.enterBackground()
        background.expire?()
        #expect(transport.sockets[0].closed?.reason == "background")
        #expect(realtime.suspended)
    }

    @Test func aMissedPongDropsTheSocket() async {
        let realtime = service()
        realtime.connect(server: server)
        await settle()
        transport.sockets[0].events.onOpen()

        clock.fire(RealtimeService.pingInterval)
        transport.sockets[0].pings[0](nil)
        clock.fire(RealtimeService.pingInterval)
        #expect(transport.sockets[0].closed == nil)
        clock.fire(RealtimeService.pingInterval)
        #expect(transport.sockets[0].closed != nil)
        #expect(realtime.connectionState == .closed)
        #expect(clock.pending.contains(0.5))
    }

    @Test func sendsOnlyWhileOpen() async {
        let realtime = service()
        realtime.connect(server: server)
        await settle()
        realtime.send(.object(["type": .string("transit:unsubscribe")]))
        transport.sockets[0].events.onOpen()
        realtime.send(.object(["type": .string("transit:unsubscribe")]))
        #expect(transport.sockets[0].sent == [#"{"type":"transit:unsubscribe"}"#])
    }
}
