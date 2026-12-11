import Foundation
import Observation
import ParchmentKit

/// Watches the bike share station the leg depends on and offers others when it runs short (`useDockWatch.ts`).
@Observable
final class DockWatchStore {
    static let shared = DockWatchStore()

    private(set) var station: StationStatus?
    private(set) var risk = DockRisk.ok
    private(set) var alternatives: [DockAlternative] = []
    private(set) var isLoadingAlternatives = false
    private(set) var isSwitching = false
    /// Set once the station is out, so the picker opens; the picker clears it.
    var pickRequested = false
    private(set) var dismissed = false

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let docks: DockService
    @ObservationIgnored private var samples: [DockSample] = []
    @ObservationIgnored private var leftBehind: Set<String> = []
    @ObservationIgnored private var watching: String?
    @ObservationIgnored private var nextCheck = Date.distantPast
    @ObservationIgnored private var loop: Task<Void, Never>?

    init(guidance: GuidanceStore = .shared, docks: DockService = .shared) {
        self.guidance = guidance
        self.docks = docks
    }

    var watched: WatchedDock? {
        guard let session = guidance.session, session.richGuidance, let puck = guidance.puck,
              let index = session.route.segment(at: puck.s)?.index
        else { return nil }
        return DockWatch.watchedDock(session.segments, current: index)
    }

    var alternative: DockAlternative? { alternatives.first }

    var options: [StationOption] {
        guard let watched else { return [] }
        return DockWatch.stationOptions(alternatives, need: watched.need, rider: guidance.puck?.position)
    }

    var stationName: String { station?.name ?? watched?.name ?? "" }

    /// "Bank St may be full when you arrive", once the station is at risk.
    var warning: String? {
        guard risk != .ok, let need = watched?.need else { return nil }
        return t("guidance.docks.\(risk == .gone ? "gone" : "atRisk").\(need.rawValue)", ["station": stationName])
    }

    func start() {
        guard loop == nil else { return }
        loop = Task { [weak self] in
            while !Task.isCancelled {
                await self?.tick()
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }

    func stop() {
        loop?.cancel()
        loop = nil
        reset()
        watching = nil
        leftBehind = []
    }

    func dismiss() { dismissed = true }

    private func key(_ dock: WatchedDock) -> String { "\(dock.boundary):\(dock.location.lat),\(dock.location.lng)" }

    private func tick() async {
        let dock = watched
        let next = dock.map(key)
        if next != watching {
            reset()
            watching = next
        }
        guard let dock, let next, Date.now >= nextCheck else { return }
        nextCheck = .distantFuture
        await check(dock, key: next)
        guard watching == next else { return }
        let approach = approach(dock)
        nextCheck = .now.addingTimeInterval(DockWatch.pollInterval(distanceM: approach.distance, etaSec: approach.seconds))
    }

    /// Metres and seconds to the watched station.
    private func approach(_ dock: WatchedDock) -> (distance: Double, seconds: Double) {
        guard let route = guidance.session?.route, let puck = guidance.puck, route.segments.indices.contains(dock.boundary) else {
            return (.infinity, .infinity)
        }
        let span = route.segments[dock.boundary]
        let distance = max(0, span.endDistance - puck.s)
        return (distance, distance / ModeProfile.of(span.mode).baseSpeed)
    }

    private func check(_ dock: WatchedDock, key: String) async {
        guard let status = try? await docks.station(at: dock.location), watching == key else { return }
        let was = risk
        station = status
        samples.append(DockSample(t: Date.now.timeIntervalSince1970, available: dock.need == .dock ? status.docks : status.bikes))
        risk = DockWatch.risk(samples, eta: Date.now.timeIntervalSince1970 + approach(dock).seconds)
        guard risk != .ok else { return }
        await loadAlternatives()
        if risk == .gone, was != .gone, !alternatives.isEmpty { pickRequested = true }
    }

    func loadAlternatives() async {
        guard let dock = watched, let session = guidance.session else { return }
        let key = key(dock)
        isLoadingAlternatives = true
        defer { isLoadingAlternatives = false }
        let onward = session.segments.indices.contains(dock.boundary + 1) ? session.segments[dock.boundary + 1].geometry.last : nil
        guard let found = try? await docks.alternatives(near: dock.location, need: dock.need, toward: onward), watching == key else { return }
        alternatives = found.filter { !leftBehind.contains($0.stationId) }
    }

    func pick(_ name: String, at location: Coordinates) async -> Bool {
        guard let dock = watched, !isSwitching else { return false }
        isSwitching = true
        defer { isSwitching = false }
        if let leaving = station?.stationId { leftBehind.insert(leaving) }
        return await guidance.switchDock(at: dock.boundary, to: StationSwitch(name: name, location: location))
    }

    func accept() async {
        if let alternative { _ = await pick(alternative.name, at: alternative.location) }
    }

    private func reset() {
        samples = []
        station = nil
        risk = .ok
        alternatives = []
        pickRequested = false
        dismissed = false
        nextCheck = .distantPast
    }
}
