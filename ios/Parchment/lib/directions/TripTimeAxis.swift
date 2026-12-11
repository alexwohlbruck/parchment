import Foundation

// The web's lib/directions/trip-time-axis.ts: the timeline's ticks, on round clock times, and its shared scale.

nonisolated enum TickIntervals: Equatable, Sendable {
    case seconds(tick: Int, label: Int)
    case minutes(tick: Int, label: Int)
}

nonisolated struct TimeTick: Equatable, Sendable {
    var time: String
    var position: Double
    var isLabel: Bool
}

nonisolated enum TripTimeAxis {
    /// How often the axis ticks and labels, for the minutes it shows.
    static func intervals(forMinutes viewMinutes: Double) -> TickIntervals {
        switch viewMinutes {
        case ...2: .seconds(tick: 10, label: 30)
        case ...4: .seconds(tick: 15, label: 60)
        case ...8: .seconds(tick: 30, label: 60)
        case ...15: .minutes(tick: 1, label: 2)
        case ...30: .minutes(tick: 2, label: 5)
        case ...60: .minutes(tick: 5, label: 10)
        case ...180: .minutes(tick: 15, label: 30)
        default: .minutes(tick: 15, label: 60)
        }
    }

    /// The ticks from `start` across `visibleMinutes`, `pxPerMinute` apart per minute.
    static func ticks(start: Date, visibleMinutes: Double, pxPerMinute: Double, intervals: TickIntervals,
                      use24Hour: Bool? = nil, timeZone: TimeZone = .current, locale: Locale = .current) -> [TimeTick] {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let end = start.addingTimeInterval(visibleMinutes * 60)
        let clock = TripDisplay.formatter(TripDisplay.clockPattern(use24Hour: use24Hour, locale: locale), timeZone: timeZone, locale: locale)
        let withSeconds = TripDisplay.formatter(TripDisplay.clockPattern(use24Hour: use24Hour, seconds: true, locale: locale),
                                                timeZone: timeZone, locale: locale)
        func position(_ date: Date) -> Double { date.timeIntervalSince(start) / 60 * pxPerMinute }

        let unit: Calendar.Component, step: Int, label: Int
        switch intervals {
        case .seconds(let tickSeconds, let labelSeconds):
            unit = .minute
            step = tickSeconds
            label = labelSeconds
        case .minutes(let tickMinutes, let labelMinutes):
            unit = .hour
            step = tickMinutes * 60
            label = labelMinutes * 60
        }
        guard step > 0, let base = calendar.dateInterval(of: unit, for: start)?.start else { return [] }
        let offset = (start.timeIntervalSince(base) / Double(step)).rounded(.up) * Double(step)
        var current = base.addingTimeInterval(max(0, offset))
        while current < start { current = current.addingTimeInterval(Double(step)) }

        var ticks: [TimeTick] = []
        while current <= end {
            let parts = calendar.dateComponents([.hour, .minute, .second], from: current)
            let totalSeconds = (parts.hour ?? 0) * 3600 + (parts.minute ?? 0) * 60 + (parts.second ?? 0)
            let formatter = (parts.second ?? 0) != 0 ? withSeconds : clock
            ticks.append(TimeTick(time: formatter.string(from: current), position: position(current), isLabel: totalSeconds % label == 0))
            current = current.addingTimeInterval(Double(step))
        }
        return ticks
    }

    /// Labels drawn from just left of their tick; one that would run into the label before it is left off, keeping its tick.
    static func fittingLabels(_ ticks: [TimeTick], width: (String) -> Double) -> [TimeTick] {
        var clearFrom = -Double.infinity
        return ticks.filter { tick in
            guard tick.isLabel else { return false }
            let left = tick.position - labelLead
            guard left >= clearFrom else { return false }
            clearFrom = left + width(tick.time) + labelGap
            return true
        }
    }

    static let labelLead = 2.0
    private static let labelGap = 6.0

    /// The timeline's scale (`TripScheduleList`): it spans every trip, and fits the second-longest trip at 1.3× when the
    /// longest is more than twice it, so an outlier doesn't squash the rest. Points per minute stay within 1.5–50.
    static func scale(segmentTimes: [Date], tripMinutes: [Double], earliest: Date, latest: Date, barWidth: Double) -> TimelineScale {
        let start = (segmentTimes + [earliest]).min()!
        let end = (segmentTimes + [latest]).max()!
        let range = max(1, end.timeIntervalSince(start) / 60)
        let durations = tripMinutes.sorted(by: >)
        let fit = durations.count >= 2 && durations[0] > 2 * durations[1] ? min(1.3 * durations[1], range) : range
        let ppm = min(50, max(1.5, barWidth / (fit + max(2, fit * 0.1))))
        return TimelineScale(start: start, rangeMinutes: range, fitMinutes: fit, pxPerMinute: ppm)
    }
}

/// The shared axis: where it starts, how many minutes it covers and fits on screen, and points per minute.
nonisolated struct TimelineScale: Equatable, Sendable {
    var start: Date
    var rangeMinutes: Double
    var fitMinutes: Double
    var pxPerMinute: Double

    private var margin: Double { max(2, fitMinutes * 0.1) }

    var visibleMinutes: Double { rangeMinutes + margin }

    /// The whole range plus the margin, in points; wider than the bar means the rows pan.
    var contentWidth: Double { visibleMinutes * pxPerMinute }

    func x(_ date: Date) -> Double { date.timeIntervalSince(start) / 60 * pxPerMinute }
}
