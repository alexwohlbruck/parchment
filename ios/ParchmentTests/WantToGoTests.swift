import Foundation
@testable import ParchmentKit
import Testing

struct WantToGoTests {
    private let utc = TimeZone(identifier: "UTC")!
    /// Thursday 10 December 2026, 18:00 UTC.
    private let now = Date(timeIntervalSince1970: 1_796_860_800 + 18 * 3600)
    private let here = Coordinates(lat: 40.7527, lng: -73.9772)

    private func place(_ id: String, metres: Double, closesIn hours: Double) -> WantToGoPlace {
        WantToGoPlace(id: id, name: id, path: "/place/\(id)", coordinates: Coordinates(lat: here.lat + metres / 111_000, lng: here.lng),
                      open: [.init(start: now.addingTimeInterval(-3600), end: now.addingTimeInterval(hours * 3600))])
    }

    @Test func theListNamedForPlacesToTryElseTheLargest() {
        let lists = [("Coffee", "Coffee", 9), ("Want to go", "MapPin", 2), ("Date night", "Heart", 4)]
        #expect(WantToGo.collection(lists, name: { $0.0 }, icon: { $0.1 }, count: { $0.2 })?.0 == "Want to go")
        let plain = [("Coffee", "Coffee", 9), ("Date night", "Heart", 4)]
        #expect(WantToGo.collection(plain, name: { $0.0 }, icon: { $0.1 }, count: { $0.2 })?.0 == "Coffee")
        #expect(WantToGo.collection([("Later", "Flag", 1), ("Coffee", "Coffee", 9)], name: { $0.0 }, icon: { $0.1 }, count: { $0.2 })?.0 == "Later")
    }

    @Test func weeklyHoursBecomeSpansIncludingPastMidnight() {
        let spans = WantToGo.spans([(4, "09:00", "17:00"), (4, "20:00", "02:00"), (5, "09:00", "17:00")], timeZone: utc, from: now, days: 2)
        #expect(spans.first == .init(start: now.addingTimeInterval(2 * 3600), end: now.addingTimeInterval(8 * 3600)))
        #expect(spans.count == 2)
    }

    @Test func openNowCloseByAndNotClosingSoonNearestFirst() {
        let picks = WantToGo.picks([place("far", metres: 900, closesIn: 3), place("near", metres: 200, closesIn: 3),
                                    place("closing", metres: 100, closesIn: 0.25), place("away", metres: 9_000, closesIn: 3)],
                                   here: here, now: now)
        #expect(picks.map(\.place.id) == ["near", "far"])
        #expect(picks[0].closes == now.addingTimeInterval(3 * 3600))
        #expect(Int(picks[0].walk! / 60) == 2)
    }

    @Test func closedPlacesAreLeftOut() {
        var closed = place("closed", metres: 100, closesIn: 3)
        closed.open = [.init(start: now.addingTimeInterval(3600), end: now.addingTimeInterval(7200))]
        #expect(WantToGo.picks([closed], here: here, now: now).isEmpty)
    }
}
