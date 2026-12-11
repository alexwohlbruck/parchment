#if DEBUG
import Foundation
import ParchmentKit

/// A day in Philadelphia, ending with a ride on the R in Brooklyn, for every day of a range, as `embed/showcase/timeline.ts` shows Timeline, plus a visited
/// place's history. Debug screenshots only.
enum TimelineFixture {
    private static let calendar = Calendar.current

    static func history(_ range: TimelineRange) -> LocationHistory {
        var entries: [LocationHistoryEntry] = []
        var day = calendar.startOfDay(for: range.start)
        while day <= range.end {
            if calendar.component(.weekday, from: day) != 1 { entries += self.day(day) }
            day = calendar.date(byAdding: .day, value: 1, to: day) ?? range.end.addingTimeInterval(1)
        }
        return LocationHistory(entries: entries, dailyStats: stats(TimelineRanges.stats(for: range)))
    }

    static let visits = PlaceVisitHistory(
        totalVisits: 12,
        lastVisit: ISODate.format(Date.now.addingTimeInterval(-3 * 86_400)),
        firstVisit: ISODate.format(Date.now.addingTimeInterval(-280 * 86_400)),
        totalDuration: 6.4 * 3600,
        recentVisits: [3, 10, 10.2, 24, 41].enumerated().map { index, daysAgo in
            let start = Date.now.addingTimeInterval(-daysAgo * 86_400)
            let duration = Double([2400, 1800, 50, 3900, 5200][index])
            return PlaceVisitSummary(id: "v\(index)", startTime: ISODate.format(start),
                                     endTime: ISODate.format(start.addingTimeInterval(duration)), duration: duration)
        }
    )

    private static let rittenhouse = Coordinates(lat: 39.9496, lng: -75.1718)
    private static let museum = Coordinates(lat: 39.9656, lng: -75.1810)
    private static let market = Coordinates(lat: 39.9533, lng: -75.1590)
    private static let hall = Coordinates(lat: 39.9489, lng: -75.1500)

    private static func day(_ day: Date) -> [LocationHistoryEntry] {
        let key = TimelineRanges.dayKey(day)
        func at(_ h: Int, _ m: Int) -> Date { calendar.date(bySettingHour: h, minute: m, second: 0, of: day) ?? day }
        func stop(_ id: String, _ name: String, _ from: Date, _ to: Date, _ point: Coordinates) -> LocationHistoryEntry {
            .stop(LocationHistoryStop(id: "\(key)-\(id)", name: name, coordinate: point, startTime: ISODate.format(from),
                                      endTime: ISODate.format(to), duration: to.timeIntervalSince(from)))
        }
        func move(_ id: String, _ mode: String, _ from: Date, _ to: Date, _ meters: Double, _ path: [Coordinates],
                  legs: [LocationHistoryTransitLeg]? = nil) -> LocationHistoryEntry {
            .segment(LocationHistorySegment(id: "\(key)-\(id)", mode: mode, startTime: ISODate.format(from), endTime: ISODate.format(to),
                                            duration: to.timeIntervalSince(from), distance: meters, geometry: path, transitLegs: legs))
        }
        return [
            stop("rittenhouse", "Rittenhouse Square", at(8, 5), at(8, 40), rittenhouse),
            move("ride", "cycling", at(8, 40), at(8, 52), 2900,
                 [rittenhouse, Coordinates(lat: 39.9530, lng: -75.1712), Coordinates(lat: 39.9580, lng: -75.1745), museum]),
            stop("museum", "Philadelphia Museum of Art", at(8, 52), at(11, 30), museum),
            move("train", "transit", at(11, 34), at(11, 48), 2600,
                 [museum, Coordinates(lat: 39.9601, lng: -75.1710), Coordinates(lat: 39.9545, lng: -75.1640), market]),
            stop("market", "Reading Terminal Market", at(11, 48), at(12, 35), market),
            move("walk", "walking", at(12, 35), at(12, 50), 1100, [market, Coordinates(lat: 39.9510, lng: -75.1545), hall]),
            stop("hall", "Independence Hall", at(12, 50), at(13, 40), hall),
            move("subway", "transit", at(16, 33), at(17, 1), 11265, fourthAvenue, legs: [rideOnTheR(at(16, 33), at(17, 1))]),
        ]
    }

    private static let barclays = Coordinates(lat: 40.6840, lng: -73.9776)
    private static let twentyFifth = Coordinates(lat: 40.6604, lng: -73.9980)
    private static let fourthAvenue = [
        barclays, Coordinates(lat: 40.6835, lng: -73.9786), Coordinates(lat: 40.6774, lng: -73.9831),
        Coordinates(lat: 40.6706, lng: -73.9888), Coordinates(lat: 40.6655, lng: -73.9929), twentyFifth,
    ]

    private static func rideOnTheR(_ from: Date, _ to: Date) -> LocationHistoryTransitLeg {
        LocationHistoryTransitLeg(
            line: LocationHistoryTransitLine(name: "R", color: "FCCC0A", textColor: "000000", routeType: "subway"),
            from: LocationHistoryStation(name: "Atlantic Av–Barclays Ctr", coordinate: barclays),
            to: LocationHistoryStation(name: "25 St", coordinate: twentyFifth),
            startTime: ISODate.format(from), endTime: ISODate.format(to), geometry: fourthAvenue)
    }

    private static func stats(_ window: TimelineRange) -> [LocationHistoryDailyStats] {
        var rows: [LocationHistoryDailyStats] = []
        var day = calendar.startOfDay(for: window.start)
        var i = 0
        while day <= window.end {
            let weekend = calendar.isDateInWeekend(day)
            let meters = Double((weekend ? 9000 : 4200) + (i * 2654) % 5200)
            rows.append(LocationHistoryDailyStats(date: TimelineRanges.dayKey(day), distance: meters, duration: meters / 2))
            day = calendar.date(byAdding: .day, value: 1, to: day) ?? window.end.addingTimeInterval(1)
            i += 1
        }
        return rows
    }
}
#endif
