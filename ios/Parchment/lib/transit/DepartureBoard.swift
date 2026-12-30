import Foundation
import ParchmentKit

/// The web's `lib/transit/run-tracking.ts`: what each of a leg's runs means for the rider. Times are epoch milliseconds.
nonisolated extension DepartureBoard {
    /// The first leg boarding transit at a known stop.
    static func boardingIndex(_ segments: [TimelineSegment]) -> Int? {
        segments.firstIndex { $0.mode == "transit" && PortolanBullets.boardingPoint($0) != nil }
    }

    static func isCurrent(_ segment: TimelineSegment, _ ms: Double) -> Bool {
        abs(ms - segment.startTime.timeIntervalSince1970 * 1000) < 30_000
    }

    /// The earliest run the rider could board: mid-trip only out of the platform wait; first, from the requested time.
    static func boardingFloor(_ segments: [TimelineSegment], _ index: Int, tripStart: Double, requested: Double) -> Double {
        let start = segments[index].startTime.timeIntervalSince1970 * 1000
        guard segments[..<index].contains(where: { $0.mode == "transit" }) else { return requested + (start - tripStart) }
        let prev = segments[index - 1]
        return prev.mode == "walking" ? prev.endTime.timeIntervalSince1970 * 1000 - (prev.waitSeconds ?? 0) * 1000 : start
    }

    /// The last 8 departed runs, then upcoming ones: at least 12, and through the planned run and the one after.
    static func window(_ runs: [Option], now: Double, planned: Double) -> [Option] {
        let cutoff = now - 30_000
        let upcoming = runs.filter { $0.ms >= cutoff }
        let selected = upcoming.firstIndex { abs($0.ms - planned) < 30_000 } ?? -1
        return Array(runs.filter { $0.ms < cutoff }.suffix(8)) + Array(upcoming.prefix(max(12, selected + 2)))
    }

    /// The alert naming this exact run.
    static func runAlert(_ alerts: [ServiceAlert], tripId: String?) -> ServiceAlert? {
        guard let tripId else { return nil }
        let local = PortolanBullets.localId(tripId)
        return alerts.first { $0.informedEntities.contains { $0.tripId != nil && $0.tripId == local } }
    }

    /// `mayNotRun`: untracked while a later run of the same line is tracked.
    static func mayNotRun(_ run: Option, in runs: [Option]) -> Bool {
        guard !run.realTime, !run.cancelled else { return false }
        let line = run.route?.shortName
        return runs.contains { other in
            other.ms > run.ms && other.realTime && !other.cancelled
                && (line == nil || other.route?.shortName == nil || other.route?.shortName == line)
        }
    }

    /// `depCountdown`: "3m ago", "departed", "now", "4 min", "1h 5m".
    static func countdown(_ ms: Double, now: Double) -> (lead: String, now: Bool) {
        let delta = ms - now
        if delta < 0 {
            let ago = max(1, Int((-delta / 60_000).rounded()))
            return (ago < 60 ? t("general.timeAgo.minutesAgo", ["n": ago]) : t("directions.departure.departed"), false)
        }
        let minutes = Int((delta / 60_000).rounded())
        if minutes == 0 { return (t("directions.departure.now"), true) }
        if minutes < 60 { return (t("directions.departure.minutes", ["n": minutes]), false) }
        let h = minutes / 60, m = minutes % 60
        return (m > 0 ? t("directions.departure.hoursMinutes", ["h": h, "m": m]) : t("directions.departure.hours", ["h": h]), false)
    }

    /// What is true about one run on the board.
    struct Card: Equatable, Sendable {
        var planned: Bool
        var state: TransitReachability.State
        var arriving: Bool
        var cancelled: Bool
        var mayNotRun: Bool
        var alert: ServiceAlert?
        var lead: String
        var clock: String
        /// The timetable time, shown struck beside a live one off by a minute or more.
        var scheduled: String?
        var delaySec: Double?
        var title: String

        var departed: Bool { state == .departed }
        var isPast: Bool { departed || cancelled }
    }

    static func card(_ run: Option, leg: Leg, planned: Bool, state: TransitReachability.State, now: Double, alert: ServiceAlert?,
                     doubtful: Bool) -> Card {
        let cancelled = run.cancelled
        let departed = state == .departed
        let countdown = countdown(run.ms, now: now)
        let clock = TripDisplay.clockCompact(Date(timeIntervalSince1970: run.ms / 1000))
        let named: [String: Any] = ["line": run.route?.shortName ?? leg.lineName ?? "", "time": TripDisplay.clock(Date(timeIntervalSince1970: run.ms / 1000))]
        let offSchedule = run.delaySec.map { abs($0) >= TransitDepartures.delayNoticeSeconds } == true && run.scheduledMs != nil
        let delay = offSchedule ? TransitDepartures.delayPhrase(run.delaySec) : nil
        let mayNotRun = doubtful && !departed && !cancelled
        let join = { (a: String, b: String?) in [a, b].compactMap { $0 }.joined(separator: " · ") }
        let title: String = if cancelled { t("directions.departure.title.cancelled", named) }
            else if mayNotRun { t("directions.departure.title.mayNotRun", named) }
            else if planned { join(t("directions.departure.title.planned"), delay) }
            else if departed { t("directions.departure.title.departed", named) }
            else if state == .unreachable { t("directions.departure.title.unreachable", named) }
            else if state == .run { t("directions.departure.title.run", named) }
            else if state == .hurry { t("directions.departure.title.hurry", named) }
            else { join(t("directions.departure.title.switchTo", named), delay) }
        return Card(planned: planned, state: state, arriving: !departed && !cancelled && countdown.now, cancelled: cancelled,
                    mayNotRun: mayNotRun, alert: alert, lead: countdown.lead, clock: clock,
                    scheduled: offSchedule ? run.scheduledMs.map { TripDisplay.clockCompact(Date(timeIntervalSince1970: $0 / 1000)) } : nil,
                    delaySec: run.delaySec, title: title)
    }
}
