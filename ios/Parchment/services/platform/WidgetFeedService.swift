import Foundation
import ParchmentKit
import WidgetKit

/// Fills the widgets' feed (`WidgetFeed`) with what only the app can work out, when the app comes to the front and
/// after the Library changes; each part no more often than it's worth.
@MainActor
final class WidgetFeedService {
    static let shared = WidgetFeedService()

    /// Habits change slowly: the timeline is read again once a day.
    private static let patternsMaxAge: TimeInterval = 24 * 3600
    private static let patternsDays = 28

    /// The lines ridden change rarely: read again once a day.
    private static let linesMaxAge: TimeInterval = 24 * 3600

    private var running: Task<Void, Never>?

    func refresh() {
        guard running == nil, AccountScope.shared.current != nil else { return }
        running = Task {
            defer { running = nil }
            var feed = WidgetFeedFile.read()
            let before = feed
            feed.trips = upcomingTrips()
            await refreshPatterns(&feed)
            await refreshLines(&feed)
            guard feed != before, AccountScope.shared.current != nil else { return }
            try? WidgetFeedFile.write(feed)
            WidgetCenter.shared.reloadAllTimelines()
        }
    }

    func wipe() {
        running?.cancel()
        WidgetFeedFile.clear()
        BulletIndexService.clear()
    }

    private func upcomingTrips(now: Date = .now) -> [LeaveByDestination] {
        SavedTripsStore.shared.trips.compactMap { trip -> LeaveByDestination? in
            guard !trip.isArchived, let body = trip.body, let start = ISODate.parse(body.startTime), start > now, let page = trip.page,
                  let end = DirectionsUrl.parse(SavedTrips.directionsQuery(body.request))?.waypoints.last
            else { return nil }
            return LeaveByDestination(id: trip.id, kind: .trip, name: trip.name?.nilIfEmpty ?? end.label ?? SavedTrips.title(body.request),
                                      coordinates: Coordinates(lat: end.lat, lng: end.lng), path: RouteParser.path(for: page),
                                      departAt: start)
        }
    }

    private func refreshLines(_ feed: inout WidgetFeed, now: Date = .now) async {
        if let at = feed.linesAt, now.timeIntervalSince(at) < Self.linesMaxAge { return }
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else { return }
        let atStops = await LineStatusService.lines(at: snapshot.stops, api: api, now: now)
        var seen = Set(atStops.map(\.id))
        let onTrips = tripLines().filter { seen.insert($0.id).inserted }
        feed.lines = LineStatus.named(atStops + onTrips)
        feed.linesAt = now
    }

    /// The lines saved trips ride, in the colours the trip card draws them.
    private func tripLines() -> [WatchedLine] {
        SavedTripsStore.shared.trips.filter { !$0.isArchived }.compactMap(\.body).compactMap { TripResponse.stored($0.trip) }
            .flatMap(\.segments).compactMap { segment -> WatchedLine? in
                guard let id = segment.transitDetails?["route"]?["id"]?.stringValue else { return nil }
                let (feedId, routeId) = TransitAlerts.splitFeedId(id)
                return WatchedLine(feedId: feedId.nilIfEmpty, routeId: routeId, name: segment.lineLongName?.nilIfEmpty ?? "",
                                   bullet: LineBullet(label: segment.lineName ?? "", color: segment.lineColor, textColor: segment.lineTextColor,
                                                      shape: segment.lineShape))
            }
    }

    private func refreshPatterns(_ feed: inout WidgetFeed, now: Date = .now) async {
        if let at = feed.patternsAt, now.timeIntervalSince(at) < Self.patternsMaxAge { return }
        guard let credentials = IntegrationsStore.shared.dawarichCredentials(),
              let snapshot = PlatformSnapshotFile.read() else { return }
        let range = TimelineRange(start: now.addingTimeInterval(-Double(Self.patternsDays) * 86_400), end: now)
        guard let history = try? await TimelineService.shared.history(range: range, stats: range, timezone: TimeZone.current.identifier,
                                                                      credentials: credentials) else { return }
        let arrivals = history.entries.compactMap { entry -> (coordinates: Coordinates, at: Date)? in
            guard case .stop(let stop) = entry, let at = ISODate.parse(stop.startTime) else { return nil }
            return (stop.coordinate, at)
        }
        let places = snapshot.frequents.map { ($0.id, $0.coordinates) } + snapshot.places.map { ($0.id, $0.coordinates) }
        feed.patterns = LeaveByPrediction.patterns(arrivals: arrivals, places: places.map { (id: $0.0, coordinates: $0.1) })
        feed.patternsAt = now
    }
}
