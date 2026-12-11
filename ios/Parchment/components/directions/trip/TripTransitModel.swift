import Foundation
import Observation
import ParchmentKit

/// The trip page's live transit (`TripDetail.vue`): each ride's departure board, its alerts, moving the trip onto another
/// run, and the automatic move off a missed one. Hands back a changed copy of the trip rather than editing it.
@Observable
final class TripTransitModel {
    private(set) var boards: [Int: [DepartureBoard.Option]] = [:]
    private(set) var alerts: [Int: [ServiceAlert]] = [:]
    private(set) var rebooking = false
    /// Why the trip is no longer on the run it was planned on.
    private(set) var switchedNote: String?
    var openAlertId: String?

    @ObservationIgnored private var schedules: [Int: [DepartureBoard.Option]] = [:]
    @ObservationIgnored private var didAutoSelect = false
    @ObservationIgnored private var pickedRunMs: Double?
    @ObservationIgnored private var tripId: String?
    @ObservationIgnored private let alertsStore: TransitAlertsStore
    @ObservationIgnored private let api: ApiClient
    @ObservationIgnored private let location: () -> (point: Coordinates, accuracy: Double)?
    /// Called with the trip moved onto another run.
    @ObservationIgnored var onChange: (TripOption) -> Void = { _ in }

    init(alertsStore: TransitAlertsStore = .shared, api: ApiClient = .shared,
         location: @escaping () -> (point: Coordinates, accuracy: Double)? = {
             LocationService.shared.location.map { (Coordinates(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude), $0.horizontalAccuracy) }
         }) {
        self.alertsStore = alertsStore
        self.api = api
        self.location = location
    }

    /// A new trip gets its own first-load pick and note.
    func reset(for trip: TripOption) {
        guard trip.id != tripId else { return }
        tripId = trip.id
        didAutoSelect = false
        pickedRunMs = nil
        switchedNote = nil
        boards = [:]
        schedules = [:]
        alerts = [:]
    }

    func board(_ index: Int) -> [DepartureBoard.Option] { boards[index] ?? [] }

    // MARK: Loading

    /// Every ride's runs from a fixed past window, its alerts, then on first load the earliest catchable run.
    func load(_ trip: TripOption, prefs: Prefs, now: Date) async {
        let nowMs = now.timeIntervalSince1970 * 1000
        let segments = trip.segments
        let requested = prefs.departureTime.flatMap(ISODate.parse).map { $0.timeIntervalSince1970 * 1000 } ?? nowMs
        var chips: [Int: [DepartureBoard.Option]] = [:]
        var schedule: [Int: [DepartureBoard.Option]] = [:]
        await withTaskGroup(of: (Int, [DepartureBoard.Option])?.self) { group in
            for (index, segment) in segments.enumerated() where segment.mode == "transit" {
                let leg = DepartureBoard.Leg(segment)
                guard let stop = leg.stop else { continue }
                let start = segment.startTime.timeIntervalSince1970 * 1000
                let floor = DepartureBoard.boardingFloor(segments, index, tripStart: trip.startTime.timeIntervalSince1970 * 1000, requested: requested)
                let from = min(floor, start, nowMs) - DepartureBoard.pastWindowMs
                let api = api
                group.addTask {
                    guard let all = try? await TransitDeparturesService.near(stop, n: 60, from: Date(timeIntervalSince1970: from / 1000), api: api)
                    else { return nil }
                    return (index, DepartureBoard.runs(DepartureBoard.pool(all, leg: leg), leg: leg, from: from))
                }
            }
            for await result in group {
                guard let (index, runs) = result else { continue }
                schedule[index] = runs
                chips[index] = DepartureBoard.window(runs, now: nowMs, planned: segments[index].startTime.timeIntervalSince1970 * 1000)
            }
        }
        guard trip.id == tripId else { return }
        boards = chips
        schedules = schedule
        await loadAlerts(trip)
        if !didAutoSelect {
            didAutoSelect = true
            await selectFirstAvailable(trip, prefs: prefs, now: nowMs)
        }
    }

    private func loadAlerts(_ trip: TripOption) async {
        var next: [Int: [ServiceAlert]] = [:]
        for (index, segment) in trip.segments.enumerated() where segment.mode == "transit" {
            guard var query = TransitAlerts.legQuery(segment) else { continue }
            let runTrips = board(index).compactMap { $0.tripId.map { TransitAlerts.splitFeedId($0).localId } }
            query.tripIds = (query.tripIds + runTrips).reduce(into: []) { if !$0.contains($1) { $0.append($1) } }
            let leg = await alertsStore.alerts(query)
            let route = await alertsStore.alerts(AlertQuery(feedId: query.feedId, routeIds: query.routeIds))
            let merged = TransitAlerts.withRouteDetours(leg, route)
            if !merged.isEmpty { next[index] = merged }
        }
        alerts = next
    }

    /// Alerts about the ride itself, in effect now, by relevance; a run's own alerts badge its chip instead.
    func legAlerts(_ index: Int, now: Date) -> [ServiceAlert] {
        TransitAlerts.sortedByRelevance((alerts[index] ?? []).filter { alert in
            alert.informedEntities.contains { $0.tripId == nil } && TransitAlerts.isInEffect(alert, now: now)
        }, now: now)
    }

    // MARK: Reachability

    struct Prefs: Equatable, Sendable {
        var bufferMinutes: Double
        var runPace: Double?
        var departureTime: String?
    }

    /// The approach walk still ahead for the trip's first ride; mid-trip only "departed" can be judged.
    func remainingWalkSec(_ trip: TripOption, _ index: Int, now: Double) -> Double {
        let segments = trip.segments
        guard !segments[..<index].contains(where: { $0.mode == "transit" }), index > 0, segments[index - 1].mode != "transit" else { return 0 }
        let prev = segments[index - 1]
        let fix = location()
        return TransitReachability.remainingAccessWalkSec(.init(
            plannedSec: TripDisplay.movingDuration(duration: prev.duration, waitSeconds: prev.waitSeconds),
            arrivalMs: prev.endTime.timeIntervalSince1970 * 1000 - (prev.waitSeconds ?? 0) * 1000,
            distanceM: prev.distance, stop: PortolanBullets.boardingPoint(segments[index]),
            position: fix?.point, accuracyM: fix?.accuracy, ridden: prev.mode != "walking"
        ), now: now)
    }

    func runFactor(_ trip: TripOption, prefs: Prefs) -> Double? {
        guard TripAdvice.walksToFirstStop(trip.segments) else { return nil }
        if let accuracy = location()?.accuracy, accuracy > TransitReachability.runMaxAccuracy { return nil }
        return prefs.runPace
    }

    func state(_ trip: TripOption, _ index: Int, _ run: DepartureBoard.Option, prefs: Prefs, now: Double) -> TransitReachability.State {
        TransitReachability.departure(run.ms, now: now, remainingWalkSec: remainingWalkSec(trip, index, now: now),
                                      graceSec: prefs.bufferMinutes * 60, runFactor: runFactor(trip, prefs: prefs))
    }

    /// The first ride as the board sees it, so the header and the board read the same numbers.
    func boarding(_ trip: TripOption, now: Double) -> (index: Int, option: TripAdvice.Boarding)? {
        let segments = trip.segments
        guard let i = segments.firstIndex(where: { $0.mode == "transit" }), i >= 1, segments[i - 1].mode != "transit",
              let current = board(i).first(where: { DepartureBoard.isCurrent(segments[i], $0.ms) })
        else { return nil }
        return (i, TripAdvice.Boarding(departAtMs: current.ms, walkSec: remainingWalkSec(trip, i, now: now)))
    }

    func advice(_ trip: TripOption, prefs: Prefs, now: Double) -> TripAdvice.Advice? {
        TripAdvice.advice(TripAdvice.Profile(trip.departureProfile), now: now, options: TripAdvice.Options(
            transitBufferMinutes: prefs.bufferMinutes, future: TripAdvice.isFuturePlan(prefs.departureTime, now: now),
            boardsAtMs: TripAdvice.boardsAt(trip.segments), runFactor: runFactor(trip, prefs: prefs), boarding: boarding(trip, now: now)?.option))
    }

    func mayNotRun(_ index: Int, _ run: DepartureBoard.Option) -> Bool {
        DepartureBoard.mayNotRun(run, in: schedules[index] ?? board(index))
    }

    /// Where the boarded run's times come from: a tracked vehicle, the timetable, or a timetable the feed doubts.
    enum Tracking { case live, scheduled, mayNotRun }

    func tracking(_ trip: TripOption, advice: TripAdvice.Advice?) -> Tracking? {
        guard let advice else { return nil }
        let segments = trip.segments
        let i = DepartureBoard.boardingIndex(segments)
        let current = i.flatMap { i in board(i).first { DepartureBoard.isCurrent(segments[i], $0.ms) } }
        if current?.realTime ?? advice.live { return .live }
        return i.flatMap { i in current.map { mayNotRun(i, $0) } } == true ? .mayNotRun : .scheduled
    }

    /// Each run's card; the planned run reads what the advice says about it when that isn't comfortable.
    func cards(_ trip: TripOption, _ index: Int, prefs: Prefs, now: Double, adviceReach: TransitReachability.State?) -> [(DepartureBoard.Option, DepartureBoard.Card)] {
        let segment = trip.segments[index]
        let leg = DepartureBoard.Leg(segment)
        let boardingIndex = boarding(trip, now: now)?.index
        return board(index).map { run in
            let planned = DepartureBoard.isCurrent(segment, run.ms)
            let reach = planned && boardingIndex == index ? adviceReach : nil
            let state = reach.flatMap { $0 == .ok ? nil : $0 } ?? self.state(trip, index, run, prefs: prefs, now: now)
            return (run, DepartureBoard.card(run, leg: leg, planned: planned, state: state, now: now,
                                             alert: DepartureBoard.runAlert(alerts[index] ?? [], tripId: run.tripId),
                                             doubtful: mayNotRun(index, run)))
        }
    }

    // MARK: Moving the trip

    private func firstCatchable(_ trip: TripOption, _ index: Int, prefs: Prefs, now: Double) -> DepartureBoard.Option? {
        board(index).first { run in
            guard !run.cancelled else { return false }
            let s = state(trip, index, run, prefs: prefs, now: now)
            return s == .ok || s == .hurry || s == .run
        }
    }

    /// The first catchable run, moved to the latest one arriving with it.
    private func best(_ trip: TripOption, _ index: Int, prefs: Prefs, now: Double) -> DepartureBoard.Option? {
        guard let first = firstCatchable(trip, index, prefs: prefs, now: now),
              let target = TripAdvice.sameArrivalDepartAt(TripAdvice.Profile(trip.departureProfile), departMs: first.ms)
        else { return firstCatchable(trip, index, prefs: prefs, now: now) }
        return board(index).first { !$0.cancelled && abs($0.ms - target) < 60_000 } ?? first
    }

    private func selectFirstAvailable(_ trip: TripOption, prefs: Prefs, now: Double) async {
        guard let index = DepartureBoard.boardingIndex(trip.segments), let best = best(trip, index, prefs: prefs, now: now),
              !DepartureBoard.isCurrent(trip.segments[index], best.ms)
        else { return }
        _ = await choose(trip, index, best.ms)
    }

    /// The rider picked a run off the board; only its departure moves them off it.
    func pick(_ trip: TripOption, _ index: Int, _ ms: Double) async {
        pickedRunMs = ms
        switchedNote = nil
        _ = await choose(trip, index, ms)
    }

    /// Once the boarded run is missed (gone while the fix says the rider isn't aboard, or out of reach and not picked),
    /// the next one. Without a fix a departed run is left alone: the rider may be on it (*Open questions* 3).
    func tick(_ trip: TripOption, prefs: Prefs, now: Date, start: Coordinates?) async {
        let nowMs = now.timeIntervalSince1970 * 1000
        guard didAutoSelect, !rebooking, let index = DepartureBoard.boardingIndex(trip.segments) else { return }
        let segment = trip.segments[index]
        guard let current = board(index).first(where: { DepartureBoard.isCurrent(segment, $0.ms) }) else { return }
        let advice = advice(trip, prefs: prefs, now: nowMs)
        let reach = advice.map { TripAdviceStatus.reach($0.state) } ?? state(trip, index, current, prefs: prefs, now: nowMs)
        let here = location()?.point
        let missed = reach == .departed
            ? here != nil && !TransitReachability.seemsAboard(here, stop: PortolanBullets.boardingPoint(segment), start: start)
            : reach == .unreachable && current.ms != pickedRunMs
        guard missed, let next = best(trip, index, prefs: prefs, now: nowMs), await choose(trip, index, next.ms) else { return }
        let clock = { (ms: Double) in TripDisplay.clockCompact(Date(timeIntervalSince1970: ms / 1000)) }
        switchedNote = t("directions.advice.switched.\(reach == .departed ? "missed" : "tooFar")",
                         ["line": next.route?.shortName ?? segment.lineName ?? "", "time": clock(next.ms), "from": clock(current.ms)])
    }

    /// The next run of a ride's line at or after `min`: from the cached schedule when it reaches back that far.
    private func nextDeparture(_ trip: TripOption, _ index: Int, after min: Double) async -> Double? {
        let schedule = schedules[index] ?? []
        if let first = schedule.first, first.ms <= min, let cached = schedule.first(where: { $0.ms >= min && !$0.cancelled }) {
            return cached.ms
        }
        return await TransitDeparturesService.nextRun(DepartureBoard.Leg(trip.segments[index]), after: min, api: api)
    }

    private func choose(_ trip: TripOption, _ index: Int, _ ms: Double) async -> Bool {
        guard !rebooking else { return false }
        rebooking = true
        defer { rebooking = false }
        guard let moved = await TripRebooking.change(trip, segment: index, to: ms, next: { i, min in
            await self.nextDeparture(trip, i, after: min)
        }) else { return false }
        onChange(moved)
        return true
    }
}
