import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

private let server = URL(string: "https://api.parchment.app")!
private let here = Coordinates(lat: 40.7527, lng: -73.9772)
private let now = Date(timeIntervalSince1970: 1_800_000_000)

private func line(_ label: String = "4", departures: [Double] = [4, 12], realtime: Bool = true) -> NearbyStation.Line {
    NearbyStation.Line(routeKey: label, routeId: label, bullet: LineBullet(label: label, color: "00933C"), headsign: "Woodlawn",
                       departures: departures.map { now.addingTimeInterval($0 * 60) }, realtime: realtime)
}

struct WatchProtocolTests {
    @Test func newKindsSurviveTheTrip() throws {
        let screen = WatchScreen(width: 208, height: 248, scale: 2)
        let messages: [WatchMessage] = [
            .hello(WatchHello(deviceId: "d", model: "Watch7,1", appVersion: "1.0", screen: screen)),
            .steps([WatchRoute.Step(id: 2, maneuver: "left", text: "Turn left onto E 34th St", distance: 650)]),
            .command(.requestSnapshot(WatchSnapshotRequest(kind: .friend, key: "friend-sam", pin: here, friend: "sam", screen: screen))),
            .command(.addRecent(.init(kind: .search, title: "coffee", query: "coffee"))),
        ]
        for message in messages {
            #expect(WatchMessage(try message.encoded()) == message)
        }
    }

    @Test func aContextFromBeforeTripsAndRemindersStillReads() throws {
        let json = #"""
        {"version":1,"account":{"handle":"h","server":"https://api.parchment.app"},
         "settings":{"units":"metric","language":"en-US"},
         "frequents":[],"favourites":[],"savedStops":[],"recents":[],"friends":[],"tripMemory":{"destinations":[],"rides":[]},"sentAt":1800000000000}
        """#
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        let context = try decoder.decode(WatchContext.self, from: Data(json.utf8))
        #expect(context.upcomingTrips.isEmpty)
        #expect(context.settings.haptics)
        #expect(!context.settings.leaveBy)
    }

    @Test func imagesCarryTheirKeyAsMetadata() {
        let image = WatchImage(key: "avatar-sam", kind: .avatar)
        #expect(WatchImage(metadata: image.metadata) == image)
        #expect(WatchImage(metadata: ["kind": "context"]) == nil)
        #expect(WatchImage(metadata: nil) == nil)
    }

    @Test func aRouteMapIsSixteenByTenAndTheOthersFillTheScreen() {
        let screen = WatchScreen(width: 208, height: 248, scale: 2)
        #expect(WatchSnapshotRequest(kind: .route, key: "r", screen: screen).size == (208, 130))
        #expect(WatchSnapshotRequest(kind: .guidance, key: "g", screen: screen).size == (208, 248))
    }

    @Test func aRouteKeyChangesWithTheModeAndTheEnds() {
        let line = [here, Coordinates(lat: 40.7484, lng: -73.9857)]
        #expect(WatchSnapshotRequest.routeKey(line, mode: "walking") == WatchSnapshotRequest.routeKey(line, mode: "walking"))
        #expect(WatchSnapshotRequest.routeKey(line, mode: "walking") != WatchSnapshotRequest.routeKey(line, mode: "driving"))
        #expect(WatchSnapshotRequest.routeKey(line, mode: "walking") != WatchSnapshotRequest.routeKey(line.reversed(), mode: "walking"))
    }
}

struct WatchPolylineTests {
    @Test func aShortLineIsLeftAlone() {
        let line = (0..<10).map { Coordinates(lat: 40 + Double($0) * 0.001, lng: -73) }
        #expect(WatchPolyline.simplified(line) == line)
    }

    @Test func aLongLineFitsTheLimitAndKeepsItsEnds() {
        let line = (0..<2_000).map { i in Coordinates(lat: 40 + Double(i) * 0.0001, lng: -73 + sin(Double(i) / 30) * 0.01) }
        let simplified = WatchPolyline.simplified(line, limit: 120)
        #expect(simplified.count <= 120)
        #expect(simplified.first == line.first)
        #expect(simplified.last == line.last)
    }

    @Test func aStraightLineIsItsEnds() {
        let line = (0..<500).map { Coordinates(lat: 40 + Double($0) * 0.0001, lng: -73 + Double($0) * 0.0001) }
        #expect(WatchPolyline.simplified(line, limit: 100) == [line.first!, line.last!])
    }
}

struct WatchNearbyTests {
    @Test func theWatchsOwnFixWinsThenThePhones() {
        let phone = Coordinates(lat: 1, lng: 1)
        #expect(WatchNearby.origin(watch: here, phone: phone) == here)
        #expect(WatchNearby.origin(watch: nil, phone: phone) == phone)
        #expect(WatchNearby.origin(watch: nil, phone: nil) == nil)
    }

    @Test func aStaleBoardSaysHowOld() {
        #expect(WatchNearby.age(fetchedAt: now, now: now.addingTimeInterval(60)) == nil)
        #expect(WatchNearby.age(fetchedAt: now, now: now.addingTimeInterval(5 * 60)) == t("place.transit.updatedAgo", ["ago": "5m ago"]))
    }

    @Test func theWalkIsAtLeastAMinute() {
        #expect(WatchNearby.walk(20) == t("watch.nearby.walk", ["duration": DurationFormat.short(60)]))
        #expect(WatchNearby.walk(80) == t("watch.nearby.walk", ["duration": DurationFormat.short(120)]))
        #expect(WatchNearby.walk(312) == t("watch.nearby.walk", ["duration": DurationFormat.short(240)]))
    }

    @Test func aRowReadsItsLineDirectionAndTimes() {
        #expect(WatchNearby.spoken(line(), now: now) == "4, Woodlawn, \(t("directions.departure.minutes", ["n": 4])), \(t("directions.departure.minutes", ["n": 12]))")
    }

    @Test func countdownRemindsTwoMinutesBeforeAndShowsUntilTwoAfter() {
        let countdown = DepartureCountdown(station: "Grand Central", line: line(), departs: now.addingTimeInterval(10 * 60))
        #expect(countdown.reminder(now: now) == now.addingTimeInterval(8 * 60))
        #expect(countdown.reminder(now: now.addingTimeInterval(9 * 60)) == nil)
        #expect(countdown.isLive(now: now.addingTimeInterval(11 * 60)))
        #expect(!countdown.isLive(now: now.addingTimeInterval(13 * 60)))
    }

    @Test func glancesKeepOnlyRunningCountdowns() {
        var glances = WatchGlances()
        glances.countdowns = [DepartureCountdown(station: "A", line: line(), departs: now),
                              DepartureCountdown(station: "B", line: line(), departs: now.addingTimeInterval(600))]
        #expect(glances.liveCountdowns(now: now.addingTimeInterval(5 * 60)).map(\.station) == ["B"])
    }
}

struct WatchTravelTimeRoundingTests {
    @Test func rowsSayWholeMinutes() {
        #expect(WatchTravelTime.leaveIn(157, mode: "transit").text == t("platform.widget.leaveBy.leaveIn", ["duration": DurationFormat.short(180)]))
        #expect(WatchTravelTime.duration(16 * 60 + 20, mode: "walking").text == DurationFormat.short(16 * 60))
        #expect(WatchTravelTime.duration(20, mode: "walking").text == DurationFormat.short(60))
    }
}

struct GlanceTimelineTests {
    @Test func anEntryEachTimeTheMinutesChange() {
        let leave = now.addingTimeInterval(5 * 60 + 30)
        let moments = GlanceTimeline.minutes(from: now, until: leave)
        #expect(moments.first == now)
        #expect(moments.dropFirst().map { leave.timeIntervalSince($0) } == [300, 240, 180, 120, 60])
        #expect(moments.map { GlanceTimeline.minutesLeft(leave, now: $0) } == [6, 5, 4, 3, 2, 1])
    }

    @Test func noMoreThanAnHourAheadAndNothingForThePast() {
        #expect(GlanceTimeline.minutes(from: now, until: now.addingTimeInterval(5 * 3600)).count == GlanceTimeline.horizon)
        #expect(GlanceTimeline.minutes(from: now, until: now.addingTimeInterval(-60)) == [now])
        #expect(GlanceTimeline.minutes(from: now, until: nil) == [now])
    }
}

struct WatchLeaveByTests {
    private let plan = LeavePlan(leave: now.addingTimeInterval(20 * 60), arrive: now.addingTimeInterval(50 * 60), mode: "transit",
                                 rides: [.init(bullet: LineBullet(label: "4"), departs: now.addingTimeInterval(26 * 60), from: "Grand Central")])

    @Test func remindsFiveMinutesBeforeLeavingOnlyWhenAskedTo() {
        #expect(WatchLeaveBy.reminder(leave: plan.leave, enabled: true, now: now) == now.addingTimeInterval(15 * 60))
        #expect(WatchLeaveBy.reminder(leave: plan.leave, enabled: false, now: now) == nil)
        #expect(WatchLeaveBy.reminder(leave: plan.leave, enabled: true, now: now.addingTimeInterval(16 * 60)) == nil)
    }

    @Test func thePlanInAFewWords() {
        let ride = now.addingTimeInterval(26 * 60).formatted(date: .omitted, time: .shortened)
        #expect(WatchLeaveBy.summary(plan) == "4 \(ride)")
        #expect(WatchLeaveBy.summary(LeavePlan(leave: now, arrive: now.addingTimeInterval(14 * 60), mode: "walking")) == DurationFormat.short(14 * 60))
        #expect(WatchLeaveBy.notification(place: "Work", plan: plan) == t("watch.leaveBy.notify", ["place": "Work", "plan": "4 \(ride)"]))
    }

    @Test func theFirstPlanStillCatchableIsCurrent() {
        let gone = LeavePlan(leave: now.addingTimeInterval(-10 * 60), arrive: now.addingTimeInterval(10 * 60), mode: "transit")
        #expect(WatchLeaveBy.current([gone, plan], arriveBy: nil, now: now) == plan)
    }

    @Test func aSavedTripLeavingSoonComesBeforeTheFrequents() {
        let context = WatchContext(
            account: .init(handle: "h", server: server), settings: .init(units: .metric, language: "en-US"),
            frequents: [.init(id: "work", kind: .work, name: "Work", coordinates: Coordinates(lat: 40.7484, lng: -73.9857), path: "/w")],
            upcomingTrips: [LeaveByDestination(id: "trip", kind: .trip, name: "Airport", coordinates: Coordinates(lat: 40.64, lng: -73.78),
                                               path: "/t", departAt: now.addingTimeInterval(3600))],
            sentAt: now
        )
        #expect(WatchLeaveBy.ranked(context, here: here, now: now).map(\.id) == ["trip", "work"])
    }
}

struct WatchFriendsTests {
    private func friend(_ handle: String, at point: Coordinates, minutesAgo: Double, place: String? = nil) -> WatchContext.Friend {
        WatchContext.Friend(handle: handle, name: handle.capitalized, coordinates: point, updatedAt: now.addingTimeInterval(-minutesAgo * 60), place: place)
    }

    @Test func nearestFirstAndADayOldLeftOut() {
        let friends = [friend("far", at: Coordinates(lat: 40.68, lng: -73.94), minutesAgo: 1),
                       friend("near", at: Coordinates(lat: 40.753, lng: -73.978), minutesAgo: 20),
                       friend("gone", at: here, minutesAgo: 25 * 60)]
        #expect(WatchFriends.rows(friends, here: here, now: now).map(\.friend.handle) == ["near", "far"])
        #expect(WatchFriends.rows(friends, here: nil, now: now).map(\.friend.handle) == ["far", "near"])
    }

    @Test func atMostTwelve() {
        let many = (0..<20).map { friend("f\($0)", at: here, minutesAgo: Double($0)) }
        #expect(WatchFriends.rows(many, here: here, now: now).count == WatchFriends.maxShown)
    }

    @Test func theLineMatchesTheFriendsWidget() throws {
        let row = try #require(WatchFriends.rows([friend("sam", at: here, minutesAgo: 5, place: "Midtown")], here: here, now: now).first)
        let line = WatchFriends.line(row, units: .imperial, now: now)
        #expect(line == t("platform.widget.friends.fresh", ["place": "Midtown", "distance": DistanceFormat.format(meters: 0, units: .imperial),
                                                             "ago": FriendsNearby.ago(row.friend.updatedAt, now: now)]))
    }

    @Test func staleAfterHalfAnHour() {
        #expect(!WatchFriends.isStale(friend("a", at: here, minutesAgo: 29), now: now))
        #expect(WatchFriends.isStale(friend("a", at: here, minutesAgo: 31), now: now))
    }
}

struct WatchSearchTests {
    @Test func resultsWithoutAPointAreDroppedAndAtMostEightKept() async throws {
        let sent = SearchCapture()
        let items = (0..<10).map { #"{"id":"n\#($0)","type":"place","title":"Cafe \#($0)","description":"Coffee","lat":40.75,"lng":-73.98}"# }
        let body = #"{"results":[{"id":"x","type":"place","title":"No point"},\#(items.joined(separator: ","))]}"#
        let (api, _) = StubServer.client { request in
            sent.url = request.url
            return .init(json: body)
        }
        let results = try await WatchSearchService.search("coffee", near: here, api: api)
        #expect(results.count == WatchSearchService.maxResults)
        #expect(results.first?.title == "Cafe 0")
        #expect(results.first?.detail == "Coffee")
        let query = URLComponents(url: try #require(sent.url), resolvingAgainstBaseURL: false)?.queryItems ?? []
        #expect(query.first { $0.name == "autocomplete" }?.value == "true")
        #expect(query.first { $0.name == "q" }?.value == "coffee")
    }

    @Test func aCategoryIsNearestFirstAndNamedByItsCategory() async throws {
        let sent = SearchCapture()
        let body = #"""
        {"results":[
          {"id":"far","name":{"value":"Far Cafe","sourceId":"osm"},"geometry":{"value":{"type":"point","center":{"lat":40.77,"lng":-73.98}},"sourceId":"osm"}},
          {"id":"near","name":{"value":"Near Cafe","sourceId":"osm"},"geometry":{"value":{"type":"point","center":{"lat":40.753,"lng":-73.977}},"sourceId":"osm"}}
        ],"hasMore":false}
        """#
        let (api, _) = StubServer.client { request in
            sent.body = request.bodyData
            return .init(json: body)
        }
        let coffee = WatchCategory.quick[1]
        let results = try await WatchSearchService.category(coffee, near: here, api: api)
        #expect(results.map(\.id) == ["near", "far"])
        #expect(results[0].detail == t(coffee.labelKey))
        let request = try #require(try JSONSerialization.jsonObject(with: sent.body) as? [String: Any])
        #expect(request["presetId"] as? String == "amenity/cafe")
        #expect((request["bounds"] as? [String: Double])?["north"] == here.lat + 0.03)
    }

    @Test func aResultsLineIsDistanceThenWhatItIs() {
        let result = WatchSearchResult(id: "1", title: "Joe", detail: "Coffee", coordinates: here)
        #expect(result.line(from: here, units: .metric) == "\(DistanceFormat.format(meters: 0, units: .metric)) · Coffee")
        #expect(result.line(from: nil, units: .metric) == "Coffee")
        #expect(WatchSearchResult(id: "2", title: "X", coordinates: here).line(from: nil, units: .metric) == nil)
    }
}

struct WatchDeepLinkTests {
    @Test func everyLinkRoundTrips() {
        for link in [WatchDeepLink.nearby, .home, .leaveBy, .guidance] {
            #expect(WatchDeepLink(link.url) == link)
        }
    }

    @Test func thePhonesActivityLinksOpenTheWatchsScreens() {
        #expect(WatchDeepLink(AppLinks.navigate) == .guidance)
        #expect(WatchDeepLink(AppLinks.path("/place/location/Grand%20Central/40.75/-73.97")) == .nearby)
        #expect(WatchDeepLink(AppLinks.path("/library")) == nil)
        #expect(WatchDeepLink(URL(string: "https://parchment.app/watch/nearby")!) == nil)
    }
}

struct WatchPhoneSideTests {
    private let snapshot = PlatformSnapshot(server: server, userId: "u", units: .metric)

    private func input(_ handle: String, at point: Coordinates, minutesAgo: Double = 1) -> WatchContextBuilder.FriendInput {
        WatchContextBuilder.FriendInput(handle: handle, name: handle.capitalized, coordinates: point, accuracy: 10,
                                        updatedAt: now.addingTimeInterval(-minutesAgo * 60), battery: 0.5)
    }

    private func known(_ handle: String, at point: Coordinates, avatar: String?) -> WidgetFriend {
        WidgetFriend(handle: handle, name: handle, initials: "X", color: "#000000", avatar: avatar, coordinates: point, updatedAt: now, place: "Midtown")
    }

    @Test func friendsKeepTheirPlaceOnlyNearWhereItWasNamedAndTheirPictureByKey() {
        let moved = Coordinates(lat: 40.70, lng: -73.99)
        let friends = WatchContextBuilder.friends([input("sam", at: here), input("jo", at: moved)],
                                                  known: [known("sam", at: here, avatar: "friend-sam.jpg"), known("jo", at: here, avatar: nil)],
                                                  here: here, now: now)
        #expect(friends.map(\.handle) == ["sam", "jo"])
        #expect(friends[0].place == "Midtown")
        #expect(friends[0].avatar == WatchImage.avatarKey("sam"))
        #expect(friends[1].place == nil)
        #expect(friends[1].avatar == nil)
        #expect(friends[0].battery == 0.5)
    }

    @Test func settingsAndTripsReachTheContext() {
        var inputs = WatchContextBuilder.Inputs(snapshot: snapshot, handle: "h", language: "en-US")
        inputs.haptics = false
        inputs.leaveBy = true
        inputs.trips = [LeaveByDestination(id: "t", kind: .trip, name: "Airport", coordinates: here, path: "/t", departAt: now)]
        let context = WatchContextBuilder.make(inputs, now: now)
        #expect(!context.settings.haptics)
        #expect(context.settings.leaveBy)
        #expect(context.upcomingTrips.map(\.id) == ["t"])
    }

    @Test func friendsCarryNoKeyMaterial() throws {
        var inputs = WatchContextBuilder.Inputs(snapshot: snapshot, handle: "h", language: "en-US")
        inputs.friends = [input("sam", at: here)]
        let json = String(decoding: try JSONEncoder().encode(WatchContextBuilder.make(inputs, now: now)), as: UTF8.self).lowercased()
        for word in ["seed", "secret", "cipher", "privatekey", "token", "pin", "ciphertext", "nonce"] {
            #expect(!json.contains("\"\(word)"), "\(word)")
        }
    }

    @Test func stepsAheadOfThePosition() {
        let route = NavRoute([GuidanceFixtures.cityDrive()])
        let ahead = WatchGuidanceSync.steps(route.steps, after: route.steps[0].index)
        #expect(ahead.map(\.id) == route.steps.dropFirst().map(\.index))
        #expect(ahead.first?.maneuver == route.steps[1].instruction.kind.rawValue)
    }

    @Test func theMapIsRedrawnOnANewStepOrEveryThirtySeconds() {
        #expect(WatchGuidanceSync.needsMap(step: 3, lastStep: 2, lastAt: now, now: now.addingTimeInterval(6)))
        #expect(!WatchGuidanceSync.needsMap(step: 3, lastStep: 2, lastAt: now, now: now.addingTimeInterval(2)))
        #expect(!WatchGuidanceSync.needsMap(step: 2, lastStep: 2, lastAt: now, now: now.addingTimeInterval(20)))
        #expect(WatchGuidanceSync.needsMap(step: 2, lastStep: 2, lastAt: now, now: now.addingTimeInterval(31)))
    }

    @Test func theActivityTapsTheWristOnlyForTurnsGetOffAndArrival() {
        let cue = { (kind: WatchGuidanceState.Cue.Kind) in WatchGuidanceState.Cue(kind: kind, id: "1") }
        #expect(WatchGuidanceSync.alertsWrist(cue(.now), haptics: true, watchActive: false, phoneInBackground: true))
        #expect(WatchGuidanceSync.alertsWrist(cue(.arrive), haptics: true, watchActive: false, phoneInBackground: false))
        #expect(!WatchGuidanceSync.alertsWrist(cue(.prepare), haptics: true, watchActive: false, phoneInBackground: false))
        #expect(!WatchGuidanceSync.alertsWrist(cue(.now), haptics: false, watchActive: false, phoneInBackground: false))
        #expect(!WatchGuidanceSync.alertsWrist(cue(.now), haptics: true, watchActive: true, phoneInBackground: false))
        #expect(WatchGuidanceSync.alertsWrist(cue(.getOff), haptics: true, watchActive: false, phoneInBackground: false))
        #expect(!WatchGuidanceSync.alertsWrist(cue(.getOff), haptics: true, watchActive: false, phoneInBackground: true))
    }

    @Test func theWatchSwitchesSyncWithGuidancePreferences() {
        #expect(GuidancePreferences.defaults.watchHaptics)
        #expect(!GuidancePreferences.defaults.watchLeaveBy)
        var prefs = GuidancePreferences()
        prefs.watchHaptics = false
        prefs.watchLeaveBy = true
        let read = GuidancePreferences.merge(prefs.json)
        #expect(!read.watchHaptics)
        #expect(read.watchLeaveBy)
        #expect(read.unread.isEmpty)
    }

    @Test func aWatchSessionIsNamedForTheWatch() {
        #expect(SessionLabel.watchLabel(platform: "watchos", model: "Watch7,5") == "\(t("watch.sessions.appleWatch")) · Watch7,5")
        #expect(SessionLabel.watchLabel(platform: "wearos", model: nil) == "\(t("watch.sessions.wearOs")) · Parchment")
        #expect(SessionLabel.watchLabel(platform: nil, model: "x") == nil)
    }
}

private nonisolated final class SearchCapture: @unchecked Sendable {
    var url: URL?
    var body = Data()
}
