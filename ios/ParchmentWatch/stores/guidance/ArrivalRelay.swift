import Foundation
import Observation
import ParchmentKit

/// Share arrival (31o) from the watch: the phone does the sharing, so the watch only asks it, for a trip guided on
/// either device. With the phone out of reach the latest request waits for it, and is dropped once stale
/// (`WatchArrival.isStale`).
@Observable
final class ArrivalRelay {
    static let shared = ArrivalRelay()

    /// The trip as last asked of the phone.
    private(set) var trip: WatchArrival?
    /// Waiting for the phone.
    private(set) var isQueued = false

    @ObservationIgnored private var pending: WatchArrival?
    @ObservationIgnored private var observing = false
    @ObservationIgnored private let now: () -> Date

    init(now: @escaping () -> Date = Date.init) {
        self.now = now
    }

    /// Whom the user can choose: the friends 31m's keys name, else those the phone last sent.
    var friends: [(handle: String, name: String)] {
        if let keys = WatchKeysStore.shared.keys, !keys.friendKeys.isEmpty {
            return keys.friendKeys.map { ($0.handle, $0.name?.nilIfEmpty ?? Handle.alias(of: $0.handle)) }
        }
        return (WatchContextStore.shared.context?.friends ?? []).map { ($0.handle, $0.name) }
    }

    func share(with handles: [String], state: WatchGuidanceState) async {
        let request = WatchArrival(handles: handles, destination: state.destination, arrivesAt: state.arrival, sentAt: now())
        trip = request
        observe()
        await send(request)
    }

    /// The phone came back.
    func flush() async {
        guard let pending else { return }
        if pending.isStale(now: now()) {
            self.pending = nil
            isQueued = false
            return
        }
        await send(pending)
    }

    func wipe() {
        trip = nil
        pending = nil
        isQueued = false
    }

    /// A phone busy drawing its map can take longer than the usual 2 s to acknowledge.
    static let replyTimeout: Duration = .seconds(10)

    private func send(_ request: WatchArrival) async {
        var sent = await PhoneLink.shared.send(.shareArrival(request), timeout: Self.replyTimeout) == .ok
        if !sent, PhoneLink.shared.isReachable { sent = await PhoneLink.shared.send(.shareArrival(request), timeout: Self.replyTimeout) == .ok }
        pending = sent ? nil : request
        isQueued = !sent
    }

    /// Follows the trip on screen, the watch's own or the phone's mirrored: a moved arrival time, arrival or the end.
    private func observe() {
        guard !observing else { return }
        observing = true
        withObservationTracking {
            _ = WatchGuidanceSession.shared.state
            _ = GuidanceMirrorStore.shared.state
        } onChange: {
            Task { @MainActor in
                ArrivalRelay.shared.observing = false
                ArrivalRelay.shared.guidanceChanged()
            }
        }
    }

    private func guidanceChanged() {
        guard let trip, trip.state == .onTheWay else { return }
        observe()
        let state = WatchGuidanceSession.shared.state ?? GuidanceMirrorStore.shared.state
        guard let next = trip.next(arrivesAt: state?.arrival ?? trip.arrivesAt, arrived: state?.arrived ?? false,
                                   active: state?.active ?? false, now: now())
        else { return }
        self.trip = next
        Task { await send(next) }
    }
}
