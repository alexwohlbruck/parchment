import Foundation
import Observation
import ParchmentKit

/// Works out which run the rider actually boarded, retargets the ride to it, and asks when it can't tell
/// (`useVehicleSwitch.ts`). Before boarding it says where the booked vehicle is and retimes the wait to it.
@Observable
final class VehicleSwitchStore {
    static let shared = VehicleSwitchStore()

    struct Question: Equatable {
        var segmentIndex: Int
        var options: [RankedCandidate]
        var routeType: String?
    }

    /// Where the booked vehicle is against the boarding stop, while waiting for it.
    struct BoardingApproach: Equatable {
        var segmentIndex: Int
        var approach: Approach
    }

    private(set) var question: Question?
    private(set) var approach: BoardingApproach?

    private static let refreshMs = 30_000.0
    /// Waiting at the stop, the vehicle's whereabouts are what the rider is watching.
    private static let waitingRefreshMs = 15_000.0
    /// Soon after a run seems gone, check the feed hasn't just got it running late.
    private static let missedRefreshMs = 15_000.0
    /// Long enough into the ride that an unanswered question has nothing left to settle.
    private static let giveUpAfterMs = 15 * 60_000.0
    /// Time in hand, beyond the walk to the stop, before an earlier run is worth switching to.
    private static let catchMarginMs = 60_000.0

    private final class Watch {
        let segmentIndex: Int
        var plannedTripId: String?
        /// The rider picked this run, so a sooner one isn't swapped in for it.
        var chosen = false
        let alightStop: String?
        let observer: RideObserver
        var set: CandidateSet?
        var fetchedAt = 0.0
        var fetching = false
        var done = false
        var ridingSinceMs: Double?
        /// The booked run seen gone past the stop; a vehicle only gets further away after that.
        var left: (tripId: String, atMs: Double)?
        var track: [(tripId: String, sample: ClosingSample)] = []

        init(segmentIndex: Int, segment: TransitSegmentInput, stops: [RideStop]) {
            self.segmentIndex = segmentIndex
            plannedTripId = segment.tripId
            alightStop = stops.last?.key
            observer = RideObserver(stops)
        }
    }

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let service: VehicleCandidatesService
    @ObservationIgnored private var watcher: Task<Void, Never>?
    @ObservationIgnored private var current: Watch?
    @ObservationIgnored private var watchedRoute: NavRoute?
    @ObservationIgnored private var retargeting = false
    @ObservationIgnored private var queued: VehicleCandidate?

    init(guidance: GuidanceStore = .shared, service: VehicleCandidatesService = .shared) {
        self.guidance = guidance
        self.service = service
    }

    func start() {
        guard watcher == nil else { return }
        watcher = Task { [weak self] in
            while !Task.isCancelled {
                self?.tick()
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }

    func stop() {
        watcher?.cancel()
        watcher = nil
        current = nil
        question = nil
        approach = nil
    }

    private var nowMs: Double { Date.now.timeIntervalSince1970 * 1000 }

    /// The rider's answer; nil is "none of these", which keeps the current guess.
    func answer(_ candidate: VehicleCandidate?) {
        if let current { settle(current, candidate) }
    }

    /// The rider's own pick of run for ride `segmentIndex`, before boarding.
    func choose(_ segmentIndex: Int, candidate: VehicleCandidate, known: [String],
                early: (exit: EarlyExit, walk: [String: JSONValue])? = nil) async {
        if let current, current.segmentIndex == segmentIndex {
            current.plannedTripId = candidate.tripId
            current.chosen = true
        }
        if let early {
            guidance.rideToExit(segmentIndex, candidate: candidate, known: known, exit: early.exit, walk: early.walk)
        } else {
            await guidance.retargetRide(segmentIndex, candidate: candidate, known: known)
        }
    }

    private func watch(for index: Int) -> Watch? {
        guard let route = guidance.session?.route, guidance.transitInputs.indices.contains(index) else { return nil }
        let segment = guidance.transitInputs[index]
        guard segment.mode == "transit" else { return nil }
        return Watch(segmentIndex: index, segment: segment, stops: TransitProgress.rideStops(route, segmentIndex: index, segment: segment))
    }

    private func tick() {
        guard let stage = guidance.transit, let puck = guidance.puck, guidance.session != nil else {
            if approach != nil { approach = nil }
            return
        }
        if case .missedStop = stage { return }
        let index = stage.segmentIndex
        if current?.segmentIndex != index || guidance.session?.route != watchedRoute {
            question = nil
            watchedRoute = guidance.session?.route
            current = watch(for: index)
        }
        guard let watched = current else { return }
        let nowMs = nowMs
        let riding = stage.ride != nil
        if riding {
            watched.ridingSinceMs = watched.ridingSinceMs ?? nowMs
            followVehicle(watched)
            if approach != nil { approach = nil }
        }
        if watched.done { return }
        // An estimated puck follows the plan's timetable, so it says nothing about which run this is.
        let estimated = guidance.rideEstimate.map { !$0.fresh } ?? false
        if (puck.snapped || riding) && !estimated {
            watched.observer.update(RideSample(s: puck.s, speed: puck.speed, snapped: puck.snapped, position: puck.position, nowMs: nowMs,
                                               fixMs: guidance.lastFixTime.map { $0 * 1000 }))
        }
        if nowMs - watched.fetchedAt > refresh(stage), !watched.fetching { Task { await refresh(watched) } }
        #if DEBUG
        if (LaunchOptions.expand ?? "").contains("vehicle-question") { return stageQuestion(watched) }
        #endif

        // Underground there is often no fix to time the boarding by, so the runs that could have left between sightings stand.
        guard riding, let set = watched.set, let boardedAt = watched.observer.boardedAtMs ?? watched.ridingSinceMs else { return }
        if nowMs - boardedAt > Self.giveUpAfterMs { return settle(watched, nil) }
        let alightStop = watched.alightStop.flatMap { set.known.contains($0) ? $0 : nil }
        let ranked = VehicleSwitch.rank(set, evidence: watched.observer.evidence(ridingSinceMs: watched.ridingSinceMs),
                                        plannedTripId: watched.plannedTripId, nowMs: nowMs)
        let best: VehicleCandidate
        switch VehicleSwitch.verdict(ranked, alightStop: alightStop) {
        case .unknown: return
        case .settled(let candidate): return settle(watched, candidate)
        case .guess(let candidate):
            best = candidate
            question = nil
        case .ask(let options):
            guard let first = options.first else { return }
            best = first.candidate
            let next = Question(segmentIndex: watched.segmentIndex, options: options,
                                routeType: best.routeType ?? guidance.transitInputs[safe: watched.segmentIndex]?.routeType)
            let asked = question
            if asked?.options.map(\.candidate.tripId) != next.options.map(\.candidate.tripId) { question = next }
            if asked == nil { guidance.askWhichVehicle(watched.segmentIndex) }
        }
        if guidance.transitInputs[safe: watched.segmentIndex]?.tripId != best.tripId { Task { await retarget(watched, best) } }
    }

    #if DEBUG
    /// Asks about the feed's next runs from the stop as if the ride couldn't tell them apart, for screenshots.
    private func stageQuestion(_ watched: Watch) {
        guard question == nil, let candidates = watched.set?.candidates.prefix(3), candidates.count >= 2 else { return }
        let options = candidates.map { RankedCandidate(candidate: $0, probability: 1 / Double(candidates.count)) }
        question = Question(segmentIndex: watched.segmentIndex, options: options,
                            routeType: guidance.transitInputs[safe: watched.segmentIndex]?.routeType)
    }
    #endif

    private func refresh(_ stage: TransitStage) -> Double {
        switch stage {
        case .missedVehicle: Self.missedRefreshMs
        case .wait: Self.waitingRefreshMs
        default: Self.refreshMs
        }
    }

    private func refresh(_ watched: Watch) async {
        guard let segment = guidance.session?.segments[safe: watched.segmentIndex] else { return }
        watched.fetching = true
        watched.fetchedAt = nowMs
        defer { watched.fetching = false }
        guard let set = await service.candidates(for: segment, earliestMs: readyAt(watched, nowMs: nowMs)), current === watched else { return }
        watched.set = set
        if guidance.transit?.ride == nil { await retime(watched, set) }
    }

    /// Before boarding, the soonest run the rider can still make is the one to wait for: an earlier one, else the booked
    /// run as the feed times it.
    private func retime(_ watched: Watch, _ set: CandidateSet) async {
        guard let segment = guidance.transitInputs[safe: watched.segmentIndex] else { return }
        let nowMs = nowMs
        if let ready = readyAt(watched, nowMs: nowMs), !watched.chosen,
           let earlier = VehicleSwitch.earlierRun(segment, set: set, readyMs: ready, alightStop: watched.alightStop) {
            watched.plannedTripId = earlier.tripId
            return await retarget(watched, earlier)
        }
        let booked = set.candidates.first { $0.tripId == segment.tripId }
        let seen = booked.flatMap { approach(to: watched.segmentIndex, run: $0, nowMs: nowMs) }
        if let booked, let seen { await retimeFromPosition(watched, run: booked, approach: seen, known: set.known, nowMs: nowMs) }
        let gone = booked != nil && watched.left?.tripId == booked?.tripId
        approach = seen.map { seen in
            var shown = seen
            shown.passed = seen.passed || gone
            return BoardingApproach(segmentIndex: watched.segmentIndex, approach: shown)
        }
        if booked != nil && seen != nil { return }
        if let run = VehicleSwitch.liveRun(segment, set: set, nowMs: nowMs) {
            await guidance.retimeRide(watched.segmentIndex, candidate: run, known: set.known)
        }
    }

    private func boardingPath(_ index: Int) -> BoardingPath? {
        guard let route = guidance.session?.route, let segment = guidance.transitInputs[safe: index] else { return nil }
        let stops = TransitProgress.rideStops(route, segmentIndex: index, segment: segment)
        guard let board = stops.first, let alight = stops.last else { return nil }
        return BoardingPath(route: route.line, boardS: board.s, alightS: alight.s, stop: segment.departureStop?.location ?? route.point(at: board.s))
    }

    private func approach(to index: Int, run: VehicleCandidate, nowMs: Double) -> Approach? {
        guard let path = boardingPath(index), let position = run.position else { return nil }
        return VehicleApproach.approach(path, fix: position, nowMs: nowMs)
    }

    private func closing(_ watched: Watch, tripId: String, _ approach: Approach) -> Double? {
        let kept = watched.track.filter {
            $0.tripId == tripId && approach.atMs - $0.sample.atMs <= VehicleApproach.closingWindowMs && $0.sample.atMs < approach.atMs
        }
        watched.track = kept + [(tripId, ClosingSample(atMs: approach.atMs, meters: approach.meters))]
        return VehicleApproach.closingSpeed(watched.track.map(\.sample))
    }

    /// The booked run's departure from where its vehicle is, which outlasts a prediction the feed has let lapse.
    private func retimeFromPosition(_ watched: Watch, run: VehicleCandidate, approach: Approach, known: [String], nowMs: Double) async {
        guard let segment = guidance.transitInputs[safe: watched.segmentIndex], let planned = segment.startMs, let end = segment.endMs,
              let path = boardingPath(watched.segmentIndex)
        else { return }
        let pace = VehicleApproach.ridePace(path, startMs: planned, endMs: end)
        let left = watched.left.flatMap { $0.tripId == run.tripId ? $0 : nil }
        let departure = left?.atMs ?? VehicleApproach.liveDepartureMs(approach, feedMs: run.departureMs, paceMps: pace, nowMs: nowMs,
                                                                         closingMps: closing(watched, tripId: run.tripId, approach))
        if left == nil, VehicleApproach.hasLeft(approach, feedMs: run.departureMs, nowMs: nowMs) { watched.left = (run.tripId, departure) }
        guard abs(departure - planned) >= VehicleSwitch.retimeMs else { return }
        await guidance.retimeRide(watched.segmentIndex, candidate: VehicleApproach.retimedRun(run, departureMs: departure), known: known)
    }

    /// When the rider could be at the stop for this ride, or nil while not headed for it.
    private func readyAt(_ watched: Watch, nowMs: Double) -> Double? {
        guard let stage = guidance.transit, let route = guidance.session?.route, let puck = guidance.puck,
              stage.segmentIndex == watched.segmentIndex
        else { return nil }
        switch stage {
        case .toStop, .wait: return nowMs + TransitProgress.secondsToStop(route, stage: stage, s: puck.s) * 1000 + Self.catchMarginMs
        default: return nil
        }
    }

    private func retarget(_ watched: Watch, _ candidate: VehicleCandidate) async {
        guard let set = watched.set else { return }
        if retargeting {
            queued = candidate
            return
        }
        retargeting = true
        await guidance.retargetRide(watched.segmentIndex, candidate: candidate, known: set.known)
        retargeting = false
        let next = queued
        queued = nil
        if let next, current === watched { await retarget(watched, next) }
    }

    private func settle(_ watched: Watch, _ candidate: VehicleCandidate?) {
        watched.done = true
        question = nil
        if let candidate { Task { await retarget(watched, candidate) } }
    }

    /// Keeps the ride estimate told where the rider's own run is, for as long as the feed places it.
    private func followVehicle(_ watched: Watch) {
        if watched.done, nowMs - watched.fetchedAt > Self.refreshMs, !watched.fetching { Task { await refresh(watched) } }
        let tripId = guidance.transitInputs[safe: watched.segmentIndex]?.tripId
        if let position = watched.set?.candidates.first(where: { $0.tripId == tripId })?.position {
            guidance.observeRideVehicle(segment: watched.segmentIndex, position: position.position, atMs: position.atMs)
        }
    }
}

private extension Array {
    subscript(safe index: Int) -> Element? { indices.contains(index) ? self[index] : nil }
}
