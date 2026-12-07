import Foundation
import Observation

/// The runs the rider could take on the ride ahead instead of the booked one (`useRunChoices.ts`): fetched once the ride
/// is pickable, kept fresh every 30 s, and listed by the run picker.
@Observable
final class RunChoicesStore {
    static let shared = RunChoicesStore()

    private(set) var segmentIndex: Int?
    private(set) var set: CandidateSet?
    private(set) var loading = false
    var picking = false {
        didSet { if picking, Date.now.timeIntervalSince1970 * 1000 - fetchedMs > Self.refreshMs { Task { await load() } } }
    }

    @ObservationIgnored private var fetchedMs = 0.0
    @ObservationIgnored private var refresher: Task<Void, Never>?
    @ObservationIgnored private let guidance = GuidanceStore.shared

    private static let refreshMs = 30_000.0

    /// Follows the pickable ride, or none.
    func follow(_ index: Int?) {
        guard index != segmentIndex else { return }
        refresher?.cancel()
        segmentIndex = index
        set = nil
        picking = false
        fetchedMs = 0
        guard index != nil else { return }
        refresher = Task { [weak self] in
            while !Task.isCancelled {
                await self?.load()
                try? await Task.sleep(for: .milliseconds(Self.refreshMs))
            }
        }
    }

    func choices(nowMs: Double, toStopSec: Double) -> [RunChoice] {
        guard let set, let index = segmentIndex, let route = guidance.session?.route, guidance.transitInputs.indices.contains(index)
        else { return [] }
        let ride = guidance.transitInputs[index]
        let alight = TransitProgress.rideStops(route, segmentIndex: index, segment: ride).last?.key
        let onFoot = TransitProgress.walksToStop(route, segmentIndex: index)
        let segments = guidance.session?.segments ?? []
        let finalWalk = index + 2 == segments.count && segments[index + 1].mode == "walking" ? segments[index + 1].duration : nil
        return RunChoices.choices(RunChoiceInput(
            set: set, bookedTripId: ride.tripId, bookedMs: ride.startMs ?? 0, alightStop: alight, nowMs: nowMs, toStopSec: toStopSec,
            runFactor: onFoot ? NavigationPreferencesStore.shared.runPace : nil, walkSec: finalWalk
        ))
    }

    func choose(_ choice: RunChoice) async {
        picking = false
        guard let index = segmentIndex, !choice.booked else { return }
        await VehicleSwitchStore.shared.choose(index, candidate: choice.candidate, known: set?.known ?? [])
    }

    private func load() async {
        guard let index = segmentIndex, let segments = guidance.session?.segments, segments.indices.contains(index) else { return }
        loading = true
        fetchedMs = Date.now.timeIntervalSince1970 * 1000
        let fresh = await VehicleCandidatesService.shared.candidates(for: segments[index], earliestMs: fetchedMs)
        guard index == segmentIndex else { return }
        if let fresh { set = fresh }
        loading = false
    }
}
