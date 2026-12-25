import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

struct DevicesTests {
    let now = Date(timeIntervalSince1970: 1_800_000_000)

    func view(_ id: String, current: Bool = false, primary: Bool = false, seen: TimeInterval? = 60, reported: TimeInterval? = 60) -> DeviceView {
        DeviceView(id: id, platform: .ios, formFactor: .phone, isPrimary: primary, isCurrent: current,
                   lastSeenAt: seen.map { now.addingTimeInterval(-$0) }, info: .init(name: id, model: id), location: nil,
                   locationUpdatedAt: reported.map { now.addingTimeInterval(-$0) })
    }

    @Test func aReportThatWontOpenReadsAsNoLocation() {
        let wire = DeviceWire(id: "d1", platform: .android, formFactor: .tablet, encryptedInfo: "x", encryptedLocation: "y",
                              locationNonce: "n", locationUpdatedAt: "2026-12-10T11:59:00.000Z", isPrimary: false, isCurrent: false)
        let device = Devices.open(wire) { _ in .init(name: "Tab", model: "Tab") } location: { _ in throw EnvelopeError.badKey }
        #expect(device.info?.name == "Tab")
        #expect(device.location == nil && device.locationUpdatedAt == nil)
    }

    @Test func thisDeviceThenThePrimaryThenTheMostRecent() {
        let sorted = Devices.sorted([view("old", seen: 600), view("primary", primary: true, seen: 3600), view("recent", seen: 0),
                                     view("this", current: true, seen: nil)])
        #expect(sorted.map(\.id) == ["this", "primary", "recent", "old"])
    }

    @Test func freshForTenMinutesAndQuietAfterADay() {
        #expect(Devices.isFresh(view("a", reported: 599), now: now))
        #expect(!Devices.isFresh(view("a", reported: 600), now: now))
        #expect(Devices.isPrimaryQuiet(view("p", seen: 24 * 3600), now: now))
        #expect(!Devices.isPrimaryQuiet(view("p", seen: 60), now: now))
    }

    @Test func theOfferAppearsOnlyOnAnotherDeviceWhileSharing() {
        let this = view("this", current: true)
        #expect(Devices.offer(devices: [this], sharing: true, now: now) == .noPrimary)
        #expect(Devices.offer(devices: [this], sharing: false, now: now) == nil)
        #expect(Devices.offer(devices: [this, view("pad", primary: true, seen: 25 * 3600)], sharing: true, now: now) == .quiet(name: "pad"))
        #expect(Devices.offer(devices: [this, view("pad", primary: true)], sharing: true, now: now) == nil)
        #expect(Devices.offer(devices: [view("this", current: true, primary: true)], sharing: true, now: now) == nil)
    }

    @Test func theFriendListNamesTheDeviceSharingTheLocation() {
        #expect(Devices.sharedFrom([view("pad", primary: true)], loaded: false) == nil)
        #expect(Devices.sharedFrom([view("this", current: true), view("pad", primary: true)], loaded: true) == "Shared from pad")
        #expect(Devices.sharedFrom([view("this", current: true)], loaded: true) == "Your location isn't being shared from any device")
    }

    @Test func kindNamesAppleDevicesByProduct() {
        #expect(Devices.kindKey(platform: .ios, formFactor: .phone) == "iphone")
        #expect(Devices.kindKey(platform: .ios, formFactor: .tablet) == "ipad")
        #expect(Devices.kindKey(platform: .android, formFactor: .tablet) == "tablet")
        #expect(DeviceModel.name(identifier: "iPhone17,1", tablet: false) == "iPhone 16 Pro")
        #expect(DeviceModel.name(identifier: "iPad99,9", tablet: true) == "iPad")
    }

    @Test func reportsRideOnFixesAtTheirOwnPace() {
        #expect(Devices.isReportDue(last: nil, now: now, still: true, pushRoute: true))
        #expect(!Devices.isReportDue(last: now.addingTimeInterval(-59), now: now, still: false, pushRoute: false))
        #expect(Devices.isReportDue(last: now.addingTimeInterval(-60), now: now, still: false, pushRoute: false))
        #expect(!Devices.isReportDue(last: now.addingTimeInterval(-6 * 60), now: now, still: true, pushRoute: true))
        #expect(Devices.isReportDue(last: now.addingTimeInterval(-6 * 60), now: now, still: true, pushRoute: false))
    }

    @Test func theMapDrawsOtherDevicesWithALocationNeverTheOneInHand() {
        var located = view("pad")
        located.location = LocationData(lat: 1, lng: 2, timestamp: 0)
        var here = view("this", current: true)
        here.location = located.location
        let devices = [here, located, view("silent", reported: nil)]
        #expect(Devices.markers(devices, showAll: true, openDeviceId: nil).map(\.id) == ["pad"])
        #expect(Devices.markers(devices, showAll: true, openDeviceId: nil).first?.coordinates == Coordinates(lat: 1, lng: 2))
    }

    @Test func withTheLayerOffOnlyTheOpenDeviceIsDrawn() {
        var pad = view("pad")
        pad.location = LocationData(lat: 1, lng: 2, timestamp: 0)
        var phone = view("phone")
        phone.location = pad.location
        #expect(Devices.markers([pad, phone], showAll: false, openDeviceId: nil).isEmpty)
        #expect(Devices.markers([pad, phone], showAll: false, openDeviceId: "phone").map(\.id) == ["phone"])
    }

    @Test func aMarkerGoesStaleWithItsReport() {
        #expect(Devices.isFresh(reportedAt: now.addingTimeInterval(-599), now: now))
        #expect(!Devices.isFresh(reportedAt: now.addingTimeInterval(-600), now: now))
    }
}

struct RelaxedCadenceTests {
    let now = Date(timeIntervalSince1970: 1_800_000_000)
    let here = Coordinates(lat: 40, lng: -75)

    @Test func aStillPhoneWithAPushRouteRefreshesEveryFifteenMinutes() {
        let sixMinutesAgo = now.addingTimeInterval(-6 * 60)
        #expect(FriendLocation.shouldBroadcast(here, now: now, retryAt: nil, lastTime: sixMinutesAgo, lastPosition: here))
        #expect(!FriendLocation.shouldBroadcast(here, now: now, retryAt: nil, lastTime: sixMinutesAgo, lastPosition: here, pushRoute: true))
        #expect(FriendLocation.shouldBroadcast(here, now: now, retryAt: nil, lastTime: now.addingTimeInterval(-15 * 60), lastPosition: here,
                                               pushRoute: true))
    }

    @Test func friendsGoStaleAfterThirtyMinutes() {
        #expect(!FriendLocation.isStale(now.addingTimeInterval(-29 * 60), now: now))
        #expect(FriendLocation.isStale(now.addingTimeInterval(-31 * 60), now: now))
    }
}

struct LocationRequestTests {
    let now = Date(timeIntervalSince1970: 1_800_000_000)

    func answer(_ status: RequestAnswer.Status, requested: TimeInterval = 0) -> RequestAnswer {
        let at = now.addingTimeInterval(-requested)
        return RequestAnswer(status: status, requestId: "r", requestedAt: ISODate.format(at), expiresAt: ISODate.format(at.addingTimeInterval(20)))
    }

    @Test func opensAskOnlyWhenTheFixIsAMinuteOld() {
        #expect(LocationRequest.shouldRequest(lastFixAt: nil, now: now))
        #expect(!LocationRequest.shouldRequest(lastFixAt: now.addingTimeInterval(-59), now: now))
        #expect(LocationRequest.shouldRequest(lastFixAt: now.addingTimeInterval(-60), now: now))
    }

    @Test func onlyWaitingAnswersShowUpdating() {
        #expect(LocationRequest.isWaiting(.requested) && LocationRequest.isWaiting(.pending))
        for status in [RequestAnswer.Status.fresh, .throttled, .unavailable] { #expect(!LocationRequest.isWaiting(status)) }
    }

    @Test func updatingEndsOnANewerFixOrAfterTwentySeconds() {
        let pending = answer(.requested, requested: 5)
        #expect(LocationRequest.isUpdating(pending, lastFixAt: now.addingTimeInterval(-600), now: now))
        #expect(!LocationRequest.isUpdating(pending, lastFixAt: now.addingTimeInterval(-1), now: now))
        #expect(!LocationRequest.isUpdating(answer(.requested, requested: 20), lastFixAt: nil, now: now))
        #expect(!LocationRequest.isUpdating(nil, lastFixAt: nil, now: now))
    }

    @Test func liveModeStopsFiveMinutesAfterTheLastInteraction() {
        #expect(LocationRequest.isLiveActive(lastInteraction: now.addingTimeInterval(-299), now: now))
        #expect(!LocationRequest.isLiveActive(lastInteraction: now.addingTimeInterval(-300), now: now))
    }

    @Test func onRequestFriendsAreDrawnOnlyWhileTheirPageIsOpen() {
        #expect(LocationRequest.isOnMap(handle: "a@x", onRequest: false, revealed: nil))
        #expect(!LocationRequest.isOnMap(handle: "a@x", onRequest: true, revealed: nil))
        #expect(!LocationRequest.isOnMap(handle: "a@x", onRequest: true, revealed: "b@x"))
        #expect(LocationRequest.isOnMap(handle: "a@x", onRequest: true, revealed: "A@X"))
    }
}

struct RequestFixTests {
    let now = Date(timeIntervalSince1970: 1_800_000_000)

    func context(age: TimeInterval?, accuracy: Double = 20, speed: Double? = nil, still: Bool = false, moving: Bool = false,
                 saving: Bool = false, budget: RequestFix.Budget = .init()) -> RequestFix.Context {
        RequestFix.Context(now: now, cached: age.map { .init(at: now.addingTimeInterval(-$0), accuracy: accuracy, speed: speed) }, still: still,
                           activityMoving: moving, saving: saving, budget: budget)
    }

    func budget(_ count: Int, high: Int = 0) -> RequestFix.Budget {
        var budget = RequestFix.Budget()
        for i in 0..<count { budget.record(i < high ? .high : .balanced, at: now.addingTimeInterval(-Double(i) * 60)) }
        return budget
    }

    @Test func aFixUnderAMinuteOldIsSentAsIs() {
        #expect(RequestFix.decide(context(age: 59)) == .cached)
    }

    @Test func aStillPhoneAnswersFromAGoodFixUnderFiveMinutes() {
        #expect(RequestFix.decide(context(age: 4 * 60, still: true)) == .cached)
        #expect(RequestFix.decide(context(age: 4 * 60, accuracy: 150, still: true)) == .locate(.balanced, timeout: 8))
        #expect(RequestFix.decide(context(age: 6 * 60, still: true)) == .locate(.balanced, timeout: 8))
        #expect(RequestFix.decide(context(age: 14 * 60, still: true, saving: true)) == .cached)
    }

    @Test func accuracyFollowsMotion() {
        #expect(RequestFix.decide(context(age: 600, moving: true)) == .locate(.high, timeout: 10))
        #expect(RequestFix.decide(context(age: 600, speed: 2)) == .locate(.high, timeout: 10))
        #expect(RequestFix.decide(context(age: nil)) == .locate(.balanced, timeout: 8))
    }

    @Test func theHourlyBudgetFallsBackToTheCache() {
        #expect(RequestFix.decide(context(age: 600, moving: true, budget: budget(4, high: 4))) == .locate(.balanced, timeout: 8))
        #expect(RequestFix.decide(context(age: 20 * 60, budget: budget(12))) == .cached)
        #expect(RequestFix.decide(context(age: 31 * 60, budget: budget(12))) == .nothing)
        #expect(RequestFix.decide(context(age: nil, budget: budget(12))) == .nothing)
    }

    @Test func lowPowerTakesNoHighAccuracyFixAndHalvesTheBudget() {
        #expect(RequestFix.decide(context(age: 600, moving: true, saving: true)) == .locate(.balanced, timeout: 8))
        #expect(RequestFix.decide(context(age: 20 * 60, saving: true, budget: budget(6))) == .cached)
    }

    @Test func fixesOlderThanAnHourLeaveTheBudget() {
        var budget = RequestFix.Budget()
        budget.record(.high, at: now.addingTimeInterval(-3601))
        #expect(budget.count(since: now) == 0 && budget.highCount(since: now) == 0)
    }

    @Test func aTimeoutSendsTheBestFixElseARecentCache() {
        let best = now.addingTimeInterval(-1)
        #expect(RequestFix.fallback(best: best, cached: nil, now: now) == best)
        #expect(RequestFix.fallback(best: nil, cached: now.addingTimeInterval(-29 * 60), now: now) != nil)
        #expect(RequestFix.fallback(best: nil, cached: now.addingTimeInterval(-31 * 60), now: now) == nil)
    }
}
