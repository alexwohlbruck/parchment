import Foundation
import Observation
import ParchmentKit

/// What's leaving near the watch (31d): one fix, then `GET /transit/departures` within 400 m, as 23i's widget does.
/// The last board is kept, so offline it shows with its age.
@Observable
final class NearbyStore {
    static let shared = NearbyStore()

    enum State: Equatable {
        case loading
        case loaded
        /// No fix from the watch or the phone: only the saved stops show.
        case noLocation
        case offline
    }

    /// Runs per line: two on the row, five on the line's page.
    static let runs = 5

    private(set) var stations: [NearbyStation]
    private(set) var fetchedAt: Date?
    private(set) var state: State = .loading

    init() {
        let glances = WatchGlancesFile.read()
        stations = glances.nearby
        fetchedAt = glances.nearbyAt
    }

    /// The board as of now, runs gone by dropped.
    func stations(at now: Date) -> [NearbyStation] {
        NearbyDepartures.at(now, stations).filter { !$0.lines.isEmpty }
    }

    func refresh(context: WatchContext?, api: ApiClient, now: Date = .now) async {
        #if DEBUG
        if LaunchFixture.name != nil { return receive(LaunchFixture.name == "nearby-empty" ? [] : WatchFixture.stations(now: now), at: now, here: WatchFixture.here) }
        #endif
        let watchFix = await WatchLocation.shared.here(fallback: nil)
        guard let here = WatchNearby.origin(watch: watchFix, phone: context?.phoneLocation) else {
            state = stations.isEmpty ? .noLocation : .loaded
            return
        }
        do {
            let stations = try await NearbyDeparturesService.stations(near: here, api: api, now: now, runs: Self.runs)
            receive(stations, at: now, here: here)
        } catch {
            state = .offline
        }
    }

    private func receive(_ stations: [NearbyStation], at now: Date, here: Coordinates) {
        self.stations = stations
        fetchedAt = now
        state = .loaded
        GlanceService.update(.nearby, now: now) { glances in
            glances.nearby = stations
            glances.nearbyAt = now
            glances.here = here
        }
    }

    func wipe() {
        stations = []
        fetchedAt = nil
        state = .loading
    }
}

/// One saved stop's board, fetched when its page opens.
@Observable
final class StopBoardModel {
    enum State: Equatable {
        case loading
        case loaded(NearbyStation?)
        case offline
    }

    let stop: WatchContext.Stop
    private(set) var state: State = .loading

    init(stop: WatchContext.Stop) {
        self.stop = stop
    }

    func refresh(api: ApiClient, now: Date = .now) async {
        #if DEBUG
        if LaunchFixture.name != nil { return state = .loaded(WatchFixture.stations(now: now).last) }
        #endif
        do {
            let stations = try await NearbyDeparturesService.stations(near: stop.coordinates, api: api, now: now, maxStations: 1, runs: NearbyStore.runs)
            state = .loaded(stations.first)
        } catch {
            state = .offline
        }
    }
}
