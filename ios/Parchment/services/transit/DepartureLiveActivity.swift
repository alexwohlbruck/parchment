#if !targetEnvironment(macCatalyst)
import ActivityKit
#endif
import Foundation
import ParchmentKit

/// The lock-screen countdown to one departure. One at a time: starting another replaces it. It ticks on its own and
/// ends 2 minutes after the run leaves, or from its Stop button. Updates are local only, so a delay posted while the app
/// is suspended shows the next time the app runs.
@MainActor
enum DepartureLiveActivity {
    struct Stop: Equatable {
        var name: String
        var path: String
        /// Where the stop is, which picks the pyramid its lines are curated in.
        var at: Coordinates?
    }

    #if targetEnvironment(macCatalyst)
    static let isAvailable = false
    static func start(_ run: TransitDeparture, route: TransitDeparture.Route, headsign: String, at stop: Stop, now: Date = .now) {}
    static func endOverdue(now: Date = .now) {}
    #else
    static var isAvailable: Bool { ActivityAuthorizationInfo().areActivitiesEnabled }

    private static var ending: Task<Void, Never>?

    static func start(_ run: TransitDeparture, route: TransitDeparture.Route, headsign: String, at stop: Stop, now: Date = .now) {
        guard isAvailable, let departure = TransitDepartures.departureDate(run, now: now) else { return }
        endAll()
        let curated = PortolanStore.shared.bullet(routeId: route.id, at: stop.at, routeType: RouteType.Value(gtfs: route.type),
                                                  names: [route.shortName, route.longName])
        let line = ActivityLine(route, curated: curated)
        let attributes = DepartureActivityAttributes(stop: stop.name, line: line, headsign: headsign, path: stop.path)
        let state = DepartureActivityAttributes.ContentState(departure: departure, realtime: run.realTime == true,
                                                             delayMinutes: run.delay.map { Int(($0 / 60).rounded()) })
        let end = departure.addingTimeInterval(DepartureActivityAttributes.lingerAfterDeparture)
        guard let activity = try? Activity.request(attributes: attributes, content: ActivityContent(state: state, staleDate: end)) else { return }
        ending = Task {
            try? await Task.sleep(for: .seconds(max(0, end.timeIntervalSinceNow)))
            guard !Task.isCancelled else { return }
            await activity.end(nil, dismissalPolicy: .immediate)
        }
    }

    /// Countdowns whose run left more than 2 minutes ago, such as one the app was suspended through.
    static func endOverdue(now: Date = .now) {
        for activity in Activity<DepartureActivityAttributes>.activities
        where activity.content.state.departure.addingTimeInterval(DepartureActivityAttributes.lingerAfterDeparture) <= now {
            Task { await activity.end(nil, dismissalPolicy: .immediate) }
        }
    }

    private static func endAll() {
        ending?.cancel()
        for activity in Activity<DepartureActivityAttributes>.activities {
            Task { await activity.end(nil, dismissalPolicy: .immediate) }
        }
    }
    #endif
}
