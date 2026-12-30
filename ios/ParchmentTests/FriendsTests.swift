import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// 20b–20e's pure rules, with the web's cases: handles, the friend cache, locations, the broadcast gate, share
/// durations and the marker motion model.
struct FriendsTests {
    private let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "America/New_York")!
        return calendar
    }()

    private func at(_ y: Int, _ m: Int, _ d: Int, _ h: Int, _ min: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min))!
    }

    // MARK: 20b

    @Test func handleInputNeedsThreeCharactersEachSideAndIsTrimmed() {
        #expect(HandleInput.isValid("bob@b.example"))
        #expect(HandleInput.isValid("  bob@b.example \n"))
        #expect(!HandleInput.isValid("bo@b.example"))
        #expect(!HandleInput.isValid("bob@ex"))
        #expect(!HandleInput.isValid("bob@b@example"))
        #expect(!HandleInput.isValid("bob"))
    }

    @Test func cachedFriendsLoseTheirKeys() {
        let friend = Friendship(id: "1", friendHandle: "bob@b.example", friendSigningKey: "s", friendEncryptionKey: "e", friendName: "Bob")
        #expect(friend.cacheable.friendSigningKey == nil && friend.cacheable.friendEncryptionKey == nil)
        #expect(friend.cacheable.friendName == "Bob")
        #expect(friend.keysFingerprint == "s|e" && friend.cacheable.keysFingerprint == nil)
    }

    @Test func displayNameFallsBackToTheAlias() {
        #expect(Friendship(id: "1", friendHandle: "bob@b.example").displayName == "bob")
        #expect(Friendship(id: "1", friendHandle: "bob@b.example", friendName: "").displayName == "bob")
        #expect(Friendship(id: "1", friendHandle: "bob@b.example", friendName: "Bob Ray").initials == "BR")
    }

    // MARK: 20d

    @Test func locationDataKeepsTheWebsOrderAndLeavesUnknownsOut() {
        let data = LocationData(lat: 40.7128, lng: -74.006, accuracy: 12, timestamp: 1_767_323_045_000, battery: 0.5, batteryCharging: true)
        #expect(data.jsonText == "{\"lat\":40.7128,\"lng\":-74.006,\"accuracy\":12,\"timestamp\":1767323045000,\"battery\":0.5,\"batteryCharging\":true}")
        #expect(LocationData(json: data.jsonText) == data)
    }

    @Test func outOfRangeLocationsAreDropped() {
        #expect(LocationData(json: "{\"lat\":91,\"lng\":0,\"timestamp\":1}") == nil)
        #expect(LocationData(json: "{\"lat\":0,\"lng\":-181,\"timestamp\":1}") == nil)
        #expect(LocationData(json: "{\"lat\":0,\"lng\":0}") == nil)
        #expect(LocationData(json: "{\"lat\":\"1\",\"lng\":0,\"timestamp\":1}") == nil)
        #expect(LocationData(json: "[]") == nil)
        #expect(LocationData(json: "{\"lat\":-90,\"lng\":180,\"timestamp\":0}") != nil)
    }

    @Test func staleAfterThirtyMinutesAndNewerIncludesEqual() {
        let now = Date(timeIntervalSince1970: 10_000)
        #expect(!FriendLocation.isStale(now.addingTimeInterval(-1800), now: now))
        #expect(FriendLocation.isStale(now.addingTimeInterval(-1801), now: now))
        #expect(FriendLocation.isNewerSample(nil, now))
        #expect(FriendLocation.isNewerSample(now, now))
        #expect(!FriendLocation.isNewerSample(now, now.addingTimeInterval(-1)))
    }

    // MARK: 20e broadcaster

    @Test func backoffDoublesFromTwoSecondsUpToFiveMinutes() {
        #expect(FriendLocation.backoff(failures: 0) == 0)
        #expect(FriendLocation.backoff(failures: 1) == 4)
        #expect(FriendLocation.backoff(failures: 3) == 16)
        #expect(FriendLocation.backoff(failures: 20) == 300)
    }

    @Test func broadcastGate() {
        let now = Date(timeIntervalSince1970: 1000)
        let here = Coordinates(lat: 40, lng: -75)
        let twoMetres = Geodesy.offset(here, meters: 2, headingDeg: 0)
        let fourMetres = Geodesy.offset(here, meters: 4, headingDeg: 0)
        #expect(FriendLocation.shouldBroadcast(here, now: now, retryAt: nil, lastTime: nil, lastPosition: nil))
        #expect(!FriendLocation.shouldBroadcast(here, now: now, retryAt: now.addingTimeInterval(1), lastTime: nil, lastPosition: nil))
        #expect(!FriendLocation.shouldBroadcast(fourMetres, now: now, retryAt: nil, lastTime: now.addingTimeInterval(-1), lastPosition: here))
        #expect(!FriendLocation.shouldBroadcast(twoMetres, now: now, retryAt: nil, lastTime: now.addingTimeInterval(-10), lastPosition: here))
        #expect(FriendLocation.shouldBroadcast(fourMetres, now: now, retryAt: nil, lastTime: now.addingTimeInterval(-10), lastPosition: here))
        #expect(FriendLocation.shouldBroadcast(here, now: now, retryAt: nil, lastTime: now.addingTimeInterval(-300), lastPosition: here))
    }

    // MARK: 20e durations

    @Test func shareExpiry() {
        let afternoon = at(2026, 11, 25, 15, 20)
        #expect(ShareDuration.oneHour.expiry(now: afternoon, calendar: calendar) == at(2026, 11, 25, 16, 20))
        #expect(ShareDuration.fourHours.expiry(now: afternoon, calendar: calendar) == at(2026, 11, 25, 19, 20))
        #expect(ShareDuration.tomorrow.expiry(now: afternoon, calendar: calendar) == at(2026, 11, 26, 9))
        #expect(ShareDuration.tomorrow.expiry(now: at(2026, 11, 26, 1, 30), calendar: calendar) == at(2026, 11, 26, 9))
        #expect(ShareDuration.tomorrow.expiry(now: at(2026, 11, 26, 5), calendar: calendar) == at(2026, 11, 27, 9))
        #expect(ShareDuration.tomorrow.expiry(now: at(2026, 11, 30, 22), calendar: calendar) == at(2026, 12, 1, 9))
        #expect(ShareDuration.indefinite.expiry(now: afternoon, calendar: calendar) == nil)
    }

    @Test func shareTimeLeftRounding() {
        let now = at(2026, 11, 25, 12)
        #expect(ShareDuration.timeLeft(at(2026, 11, 25, 12, 14), now: now) == .minutes(14))
        #expect(ShareDuration.timeLeft(now.addingTimeInterval(1), now: now) == .minutes(1))
        #expect(ShareDuration.timeLeft(at(2026, 11, 25, 15, 59), now: now) == .hours(4))
        #expect(ShareDuration.timeLeft(at(2026, 11, 25, 13, 10), now: now) == .hours(1))
        #expect(ShareDuration.timeLeft(now, now: now) == nil)
        #expect(ShareDuration.timeLeft(at(2026, 11, 25, 11), now: now) == nil)
    }

    @Test func shareStatusSaysTomorrowOnlyForTheNextDay() {
        let now = at(2026, 11, 25, 12)
        let hhmm: (Date) -> String = { "\(calendar.component(.hour, from: $0)):00" }
        #expect(ShareDuration.formatStatus(at(2026, 11, 25, 16), now: now, calendar: calendar, formatTime: hhmm)
            == "\(t("friends.sharing.until", ["time": "16:00"])) · \(t("friends.sharing.hoursLeft", ["n": 4]))")
        #expect(ShareDuration.formatStatus(at(2026, 11, 26, 9), now: now, calendar: calendar, formatTime: hhmm)
            == "\(t("friends.sharing.untilTomorrow", ["time": "9:00"])) · \(t("friends.sharing.hoursLeft", ["n": 21]))")
        #expect(ShareDuration.formatStatus(nil, now: now) == t("friends.sharing.untilTurnedOff"))
    }

    @Test func shareActiveUntilItsExpiry() {
        let now = Date(timeIntervalSince1970: 100)
        #expect(ShareDuration.isActive(enabled: true, expiresAt: nil, now: now))
        #expect(ShareDuration.isActive(enabled: true, expiresAt: now.addingTimeInterval(1), now: now))
        #expect(!ShareDuration.isActive(enabled: true, expiresAt: now, now: now))
        #expect(!ShareDuration.isActive(enabled: false, expiresAt: nil, now: now))
    }

    // MARK: Motion

    private let origin = Coordinates(lat: 40, lng: -75)

    private func moving(_ speed: Double) -> (Double) -> Coordinates {
        { ms in Geodesy.project(self.origin, speedMps: speed, headingDeg: 90, seconds: ms / 1000) }
    }

    @Test func markerPaceMatchesTheWeb() {
        #expect(MarkerPace.step(moving(0), now: 0, drawn: nil, metersPerPixel: 1).move)
        let walker = MarkerPace.step(moving(1.4), now: 100, drawn: origin, metersPerPixel: 1)
        #expect(!walker.move)
        if case .after(let ms) = walker.next { #expect(abs(ms - (0.5 - 0.14) / 1.4 * 1000) < 10) } else { Issue.record("expected a wait") }
        #expect(MarkerPace.step(moving(1.4), now: 0, drawn: origin, metersPerPixel: 500).next == .after(500))
        let rest = Geodesy.offset(origin, meters: 3, headingDeg: 0)
        #expect(MarkerPace.step({ _ in rest }, now: 0, drawn: origin, metersPerPixel: 50) == .init(position: rest, move: true, next: .done))
        #expect(MarkerPace.step({ _ in rest }, now: 0, drawn: rest, metersPerPixel: 50).move == false)
    }

    @Test func firstSampleJumpsAndLaterOnesGlideThenDeadReckon() {
        let sample = MovementInterpolation.Sample(position: origin, speed: 2, heading: 90, timestampMs: 0)
        let first = MovementInterpolation.buildTrack(rendered: nil, previous: nil, sample: sample, now: 0)
        #expect(first.segmentDuration == 0)
        let next = MovementInterpolation.Sample(position: Geodesy.offset(origin, meters: 6000, headingDeg: 90), speed: 2, heading: 90, timestampMs: 1000)
        let track = MovementInterpolation.buildTrack(rendered: origin, previous: first, sample: next, now: 0)
        #expect(track.segmentDuration == 1000)
        #expect(track.hermiteT0 != nil && track.hermiteT1 != nil)
        #expect(MovementInterpolation.predict(track, now: 0) == origin)
        let ahead = MovementInterpolation.predict(track, now: 11_000)
        #expect(abs(Geodesy.distanceMeters(next.position, ahead) - 20) < 0.5)
        #expect(MovementInterpolation.predict(track, now: 40_000) == next.position)
    }

    @Test func tweenIsClampedBetweenTwoHundredMillisecondsAndOneSecond() {
        let near = MovementInterpolation.Sample(position: Geodesy.offset(origin, meters: 1, headingDeg: 0), speed: nil, heading: nil, timestampMs: 0)
        #expect(MovementInterpolation.buildTrack(rendered: origin, previous: nil, sample: near, now: 0).segmentDuration == 200)
        #expect(MovementInterpolation.easeOut(0) == 0 && MovementInterpolation.easeOut(1) == 1 && MovementInterpolation.easeOut(0.5) == 0.875)
    }
}

/// 22b: the People layer on canvases.
struct CanvasPeopleTests {
    @Test func colorForHandleMatchesTheWeb() {
        func web(_ handle: String) -> String {
            var hash: UInt64 = 0
            for unit in handle.utf16 { hash = (hash * 31 + UInt64(unit)) % 4_294_967_296 }
            return PeopleColor.palette[Int(hash % 8)]
        }
        for handle in ["alice@a.example", "Bob@B.example", "bob@b.example", "zoë@café.example", "李@例子.example", "a"] {
            #expect(PeopleColor.name(for: handle) == web(handle))
        }
        #expect(PeopleColor.name(for: "a") == "coral")
    }

    @Test func peopleLayerDrawsHaloDotAndLabelForEachFriend() {
        let layer = CanvasLayer(["id": "cl1", "kind": "people", "visible": true])
        var context = CanvasRenderPlan.Context(dark: false)
        context.people = { [CanvasPerson(handle: "maya@p.example", name: "Maya", position: Coordinates(lat: 1, lng: 2))] }
        let plan = CanvasRenderPlan.layerPlan(layer, visible: true, key: "map", canvasId: "c1", context: context)
        #expect(plan.layers.map(\.id) == ["canvas-map-c1-cl1-halo", "canvas-map-c1-cl1-dot", "canvas-map-c1-cl1-label"])
        let feature = plan.sources.first?.spec["data"]?["features"]?.arrayValue?.first
        #expect(feature?["properties"]?["color"]?.stringValue == PeopleColor.name(for: "maya@p.example"))
        #expect(feature?["properties"]?["name"]?.stringValue == "Maya")
        let hidden = CanvasRenderPlan.layerPlan(layer, visible: false, key: "map", canvasId: "c1", context: context)
        #expect(hidden.layers.allSatisfy { !$0.visible })
        #expect(CanvasRenderPlan.layerPlan(layer, visible: true, key: "map", canvasId: "c1", context: .init(dark: false)).layers.isEmpty)
        let picky = CanvasLayer(["id": "cl1", "kind": "people", "friendHandles": ["priya@p.example"]])
        #expect(CanvasRenderPlan.layerPlan(picky, visible: true, key: "map", canvasId: "c1", context: context).layers.isEmpty)
    }
}
