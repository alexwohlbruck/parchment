import Foundation

/// How the user got around this week, from their timeline: distance, places, and each day's distance by mode.
public nonisolated struct WeekSummary: Codable, Hashable, Sendable {
    public enum Mode: String, Codable, CaseIterable, Sendable { case walking, cycling, transit, driving }

    public struct Day: Codable, Hashable, Sendable {
        public var start: Date
        /// Metres, by mode.
        public var distances: [Mode: Double]

        public var total: Double { distances.values.reduce(0, +) }
    }

    /// Metres.
    public var distance: Double
    /// Metres over the same part of last week, for the ring; nil without last week's timeline.
    public var lastWeek: Double?
    public var places: Int
    /// Places not visited the week before.
    public var newPlaces: Int
    public var days: [Day]
    /// Each mode's colour as hex, as the app draws it.
    public var colors: [Mode: String] = [:]
}

/// A timeline entry as Your week reads it.
public nonisolated enum WeekEntry: Sendable {
    case segment(mode: String, start: Date, meters: Double)
    case stop(Coordinates, start: Date)
}

public nonisolated enum YourWeek {
    /// Stops this close are the same place.
    private static let placeGrid = 0.001

    public static func mode(_ mode: String) -> WeekSummary.Mode {
        switch mode {
        case "driving", "motorcycle", "truck", "car": .driving
        case "cycling", "biking": .cycling
        case "transit", "bus", "train", "subway", "tram", "rail", "ferry": .transit
        default: .walking
        }
    }

    /// The week `now` falls in, by the calendar's own first weekday.
    public static func weekStart(_ now: Date, calendar: Calendar = .current) -> Date {
        calendar.dateInterval(of: .weekOfYear, for: now)?.start ?? calendar.startOfDay(for: now)
    }

    /// This week against the same span of last week; `entries` should reach back to last week's start.
    public static func summary(_ entries: [WeekEntry], now: Date, calendar: Calendar = .current) -> WeekSummary {
        let start = weekStart(now, calendar: calendar)
        let lastStart = calendar.date(byAdding: .day, value: -7, to: start)!
        let lastSameSpan = lastStart.addingTimeInterval(now.timeIntervalSince(start))
        var days = (0..<7).map { offset in
            WeekSummary.Day(start: calendar.date(byAdding: .day, value: offset, to: start)!, distances: [:])
        }
        var distance = 0.0, lastWeek = 0.0, sawLastWeek = false
        var placesNow = Set<String>(), placesBefore = Set<String>()
        let cell = { (p: Coordinates) in "\(Int((p.lat / placeGrid).rounded())),\(Int((p.lng / placeGrid).rounded()))" }
        for entry in entries {
            switch entry {
            case .segment(let raw, let at, let meters):
                if at >= start, at <= now {
                    distance += meters
                    let index = calendar.dateComponents([.day], from: start, to: at).day ?? 0
                    if days.indices.contains(index) { days[index].distances[mode(raw), default: 0] += meters }
                } else if at >= lastStart, at < start {
                    sawLastWeek = true
                    if at <= lastSameSpan { lastWeek += meters }
                }
            case .stop(let point, let at):
                if at >= start, at <= now { placesNow.insert(cell(point)) } else if at >= lastStart, at < start { placesBefore.insert(cell(point)) }
            }
        }
        return WeekSummary(distance: distance, lastWeek: sawLastWeek ? lastWeek : nil, places: placesNow.count,
                           newPlaces: placesNow.subtracting(placesBefore).count, days: days)
    }

    /// How full the ring is: this week over last week's same span, full at or past it.
    public static func ring(_ summary: WeekSummary) -> Double {
        guard let last = summary.lastWeek, last > 0 else { return summary.distance > 0 ? 1 : 0 }
        return min(1, summary.distance / last)
    }
}
