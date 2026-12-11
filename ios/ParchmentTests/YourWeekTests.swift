import Foundation
@testable import ParchmentKit
import Testing

struct YourWeekTests {
    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        calendar.firstWeekday = 2
        return calendar
    }

    /// Thursday 10 December 2026, 18:00 UTC; the week starts Monday the 7th.
    private let now = Date(timeIntervalSince1970: 1_796_860_800 + 18 * 3600)
    private func day(_ offset: Double, _ hour: Double = 12) -> Date { Date(timeIntervalSince1970: 1_796_601_600 + offset * 86_400 + hour * 3600) }

    @Test func thisWeeksDistanceByDayAndModeAgainstTheSameSpanOfLastWeek() {
        let entries: [WeekEntry] = [
            .segment(mode: "walking", start: day(0), meters: 1_000), .segment(mode: "driving", start: day(0, 18), meters: 8_000),
            .segment(mode: "transit", start: day(2), meters: 5_000),
            .segment(mode: "walking", start: day(-7), meters: 4_000), .segment(mode: "driving", start: day(-2), meters: 50_000),
        ]
        let summary = YourWeek.summary(entries, now: now, calendar: calendar)
        #expect(summary.distance == 14_000)
        #expect(summary.lastWeek == 4_000)
        #expect(summary.days[0].distances == [.walking: 1_000, .driving: 8_000])
        #expect(summary.days[2].total == 5_000)
        #expect(YourWeek.ring(summary) == 1)
    }

    @Test func placesCountOnceAndNewOnesWereNotVisitedTheWeekBefore() {
        let home = Coordinates(lat: 35.21, lng: -80.86), cafe = Coordinates(lat: 35.22, lng: -80.84)
        let entries: [WeekEntry] = [.stop(home, start: day(0)), .stop(Coordinates(lat: 35.21002, lng: -80.86001), start: day(1)),
                                    .stop(cafe, start: day(2)), .stop(home, start: day(-5))]
        let summary = YourWeek.summary(entries, now: now, calendar: calendar)
        #expect(summary.places == 2)
        #expect(summary.newPlaces == 1)
        #expect(summary.lastWeek == nil)
    }

    @Test func modesFoldIntoFour() {
        #expect(YourWeek.mode("biking") == .cycling)
        #expect(YourWeek.mode("subway") == .transit)
        #expect(YourWeek.mode("truck") == .driving)
        #expect(YourWeek.mode("running") == .walking)
    }
}
