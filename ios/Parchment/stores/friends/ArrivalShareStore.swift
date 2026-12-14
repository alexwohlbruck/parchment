import Foundation
import Observation
import os
import ParchmentKit

/// Share arrival (31o), sent by the phone for a trip on either device: the chosen friends get the user's location with
/// where they're headed and when they'll arrive, then *arrived*. Friends the user wasn't already sharing with are shared
/// with only for the trip: *arrived* stays up for 10 minutes, and a cancelled trip stops at once.
@Observable
final class ArrivalShareStore {
    static let shared = ArrivalShareStore()

    private(set) var trip: WatchArrival?

    @ObservationIgnored private var temporary: Set<String> = []
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "watch")
    @ObservationIgnored private let sharing: LocationSharingStore
    @ObservationIgnored private let friends: FriendsStore
    @ObservationIgnored private let now: () -> Date

    /// A share started for the trip lasts this long past the arrival time, in case the trip runs late.
    static let grace: TimeInterval = 30 * 60
    /// How long friends see *arrived* before a share started for the trip ends.
    static let arrivedFor: TimeInterval = 10 * 60

    init(sharing: LocationSharingStore = .shared, friends: FriendsStore = .shared, now: @escaping () -> Date = Date.init) {
        self.sharing = sharing
        self.friends = friends
        self.now = now
    }

    func arrival(for handle: String) -> SharedArrival? {
        guard let trip, trip.state != .cancelled, trip.handles.contains(where: { Handle.canonical($0) == Handle.canonical(handle) }) else {
            return nil
        }
        return SharedArrival(destination: trip.destination, arrivesAt: trip.arrivesAt, arrived: trip.state == .arrived)
    }

    /// A request from the watch, or the phone's own guidance moving on.
    @discardableResult
    func apply(_ request: WatchArrival) async -> WatchReply {
        log.notice("share arrival: \(request.state.rawValue, privacy: .public) to \(request.handles.count, privacy: .public) friends")
        guard !request.isStale(now: now()) else { return .error(.refused) }
        switch request.state {
        case .onTheWay:
            let started = trip?.state != .onTheWay
            trip = request
            if started {
                guard await shareWithChosen(request, until: request.arrivesAt.addingTimeInterval(Self.grace)) else { return .error(.failed) }
            } else {
                await sharing.send(to: request.handles)
            }
        case .arrived:
            switch trip?.state {
            case .onTheWay?:
                trip?.state = .arrived
                trip?.arrivesAt = request.arrivesAt
                await sharing.send(to: request.handles)
                await endTemporaryShares(after: Self.arrivedFor)
            case nil:
                trip = request
                guard await shareWithChosen(request, until: now().addingTimeInterval(Self.arrivedFor)) else { return .error(.failed) }
                temporary = []
            default:
                break
            }
        case .cancelled:
            guard trip?.state == .onTheWay else { return .ok }
            trip = nil
            await sharing.send(to: request.handles)
            await endTemporaryShares(after: nil)
        }
        return .ok
    }

    /// The phone's guidance: a moved arrival time, arrival, or the end of the trip.
    func guidanceUpdated(arrivesAt: Date, arrived: Bool, active: Bool) {
        guard let next = trip?.next(arrivesAt: arrivesAt, arrived: arrived, active: active, now: now()) else { return }
        Task { await apply(next) }
    }

    private func shareWithChosen(_ request: WatchArrival, until expiresAt: Date) async -> Bool {
        var shared = false
        for handle in request.handles {
            guard let friend = friends.friend(handle: handle) else { continue }
            if sharing.config(for: handle) != nil {
                shared = true
                continue
            }
            if await sharing.share(friend, until: expiresAt) {
                temporary.insert(Handle.canonical(handle))
                shared = true
            }
        }
        await sharing.send(to: request.handles)
        return shared
    }

    /// Shares started for the trip end now, or are cut down to end after `delay`.
    private func endTemporaryShares(after delay: TimeInterval?) async {
        let ending = temporary
        temporary = []
        for handle in ending {
            if let delay, let friend = friends.friend(handle: handle) {
                _ = await sharing.share(friend, until: now().addingTimeInterval(delay))
            } else {
                await sharing.stop(handle)
            }
        }
    }
}
