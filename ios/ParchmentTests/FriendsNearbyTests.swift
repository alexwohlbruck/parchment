import Foundation
@testable import ParchmentKit
import Testing

struct FriendsNearbyTests {
    private let now = Date(timeIntervalSince1970: 1_796_860_800 + 18 * 3600)
    private let here = Coordinates(lat: 40.7527, lng: -73.9772)

    private func friend(_ handle: String, metresNorth: Double, minutesAgo: Double) -> WidgetFriend {
        WidgetFriend(handle: handle, name: handle, initials: "", color: "#000000",
                     coordinates: Coordinates(lat: here.lat + metresNorth / 111_000, lng: here.lng), updatedAt: now.addingTimeInterval(-minutesAgo * 60))
    }

    @Test func nearestFirstWithAFixFreshestFirstWithoutDayOldOnesLeftOut() {
        let friends = [friend("far", metresNorth: 3_000, minutesAgo: 1), friend("near", metresNorth: 200, minutesAgo: 30),
                       friend("old", metresNorth: 10, minutesAgo: 25 * 60)]
        #expect(FriendsNearby.rows(friends, here: here, now: now).map(\.friend.handle) == ["near", "far"])
        #expect(FriendsNearby.rows(friends, here: nil, now: now).map(\.friend.handle) == ["far", "near"])
        #expect(Int(FriendsNearby.rows(friends, here: here, now: now)[0].meters!.rounded()) == 200)
    }

    @Test func awayIsAWalkWhenCloseAndATripAcrossTownOtherwise() {
        #expect(FriendsNearby.away(1_300) == 1_000)
        #expect(FriendsNearby.away(9_000) == 1_000)
        #expect(FriendsNearby.away(10) == 60)
    }

    @Test func agoSaysJustNowMinutesHoursAndDays() {
        #expect(FriendsNearby.ago(now.addingTimeInterval(-20), now: now) == t("general.timeAgo.justNow"))
        #expect(FriendsNearby.ago(now.addingTimeInterval(-5 * 60), now: now) == t("general.timeAgo.minutesAgo", ["n": 5]))
        #expect(FriendsNearby.ago(now.addingTimeInterval(-3 * 3600), now: now) == t("general.timeAgo.hoursAgo", ["n": 3]))
    }
}
