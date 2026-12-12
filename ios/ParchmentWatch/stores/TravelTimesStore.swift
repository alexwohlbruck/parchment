import Foundation
import Observation
import ParchmentKit

/// Travel times for the home and saved-place rows (31b), each in the mode last taken there.
@Observable
final class TravelTimesStore {
    static let shared = TravelTimesStore()

    /// One estimate request per place, for Home, Work and the other frequents plus the first favourites.
    static let favouritesTimed = 6
    /// Times older than this are fetched again when the list shows.
    static let maxAge: TimeInterval = 5 * 60

    private(set) var seconds: [String: TimeInterval] = [:]
    private(set) var loaded = false
    private(set) var online = true
    @ObservationIgnored private var fetchedAt = Date.distantPast
    @ObservationIgnored private var task: Task<Void, Never>?

    func time(for place: WatchContext.Place, in context: WatchContext, now: Date) -> WatchTravelTime {
        let mode = context.mode(to: place.coordinates)
        #if DEBUG
        if LaunchFixture.name != nil {
            return .make(estimate: WatchFixture.estimate(to: place.coordinates), leave: WatchFixture.leave(to: place.coordinates, now: now),
                         mode: mode, loaded: true, online: true, now: now)
        }
        #endif
        return .make(estimate: seconds[place.id], leave: LeaveByStore.shared.leave(for: place.id), mode: mode, loaded: loaded, online: online, now: now)
    }

    func refresh(_ context: WatchContext, api: ApiClient) {
        guard task == nil, Date.now.timeIntervalSince(fetchedAt) > Self.maxAge else { return }
        #if DEBUG
        if LaunchFixture.name != nil { return }
        #endif
        let places = context.frequents + context.favourites.prefix(Self.favouritesTimed)
        task = Task {
            defer { task = nil }
            guard let here = await WatchLocation.shared.here(fallback: context.phoneLocation) else {
                loaded = true
                return
            }
            var failed = false
            await withTaskGroup(of: (String, TimeInterval?, Bool).self) { group in
                for place in places {
                    let mode = context.mode(to: place.coordinates)
                    group.addTask {
                        do {
                            return (place.id, try await WatchEstimatesService.seconds(from: here, to: place.coordinates, mode: mode, api: api), false)
                        } catch {
                            return (place.id, nil, true)
                        }
                    }
                }
                for await (id, value, error) in group {
                    if let value { seconds[id] = value }
                    failed = failed || error
                }
            }
            online = !(failed && seconds.isEmpty)
            loaded = true
            if !failed { fetchedAt = .now }
            if let home = context.frequents.first(where: { $0.kind == .home }) {
                let seconds = seconds[home.id]
                GlanceService.update(.directionsHome) { glances in
                    glances.home = .init(destination: WatchDestination(name: home.name, coordinates: home.coordinates), seconds: seconds)
                }
            }
        }
    }

    func wipe() {
        task?.cancel()
        task = nil
        seconds = [:]
        loaded = false
        fetchedAt = .distantPast
    }
}
