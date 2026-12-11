import Foundation
import ParchmentKit
import UIKit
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
    private static let wantToGoPlaces = 12
    /// Pixels on the long side, enough for a large widget at 3×.
    private static let photoSide: CGFloat = 720
    private static let avatarSide: CGFloat = 180
    private static let friendsMaxAge: TimeInterval = 5 * 60
    /// Further than this from where their place was looked up, a friend's place is looked up again.
    private static let friendMoved: Double = 300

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
            await refreshWantToGo(&feed)
            await refreshFriends(&feed)
            await refreshWeek(&feed)
            if let here = LocationService.shared.coordinates { await AroundYouSnapshots.draw(at: here, into: &feed) }
            guard feed != before, AccountScope.shared.current != nil else { return }
            try? WidgetFeedFile.write(feed)
            WidgetCenter.shared.reloadAllTimelines()
        }
    }

    func wipe() {
        running?.cancel()
        let feed = WidgetFeedFile.read()
        (feed.wantToGo.compactMap(\.photo) + feed.friends.compactMap(\.avatar) + feed.maps.values.map(\.file)).forEach(AppGroup.remove)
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

    /// Hours change rarely: the places are read again once a day, or when the app is far from where it last read them.
    private func refreshWantToGo(_ feed: inout WidgetFeed, now: Date = .now) async {
        if let at = feed.wantToGoAt, now.timeIntervalSince(at) < Self.linesMaxAge { return }
        let collections = CollectionsStore.shared.collections.filter { !$0.isArchived && !$0.locked }
        let bookmarks = BookmarksStore.shared
        guard let list = WantToGo.collection(collections, name: CollectionDisplay.title, icon: { $0.icon },
                                             count: { bookmarks.inCollection($0.id).count }) else { return }
        let here = LocationService.shared.coordinates
        let saved = bookmarks.inCollection(list.id).filter { $0.frequentType == nil && $0.coordinates != nil }
            .sorted { a, b in here.map { a.coordinates!.meters(to: $0) < b.coordinates!.meters(to: $0) } ?? false }
            .prefix(Self.wantToGoPlaces)
        var places: [WantToGoPlace] = []
        for bookmark in saved {
            guard let route = PlaceRoute.route(externalIds: bookmark.externalIds), let point = bookmark.coordinates,
                  let place = try? await PlaceService.shared.details(for: route),
                  let hours = place.openingHours?.value, !hours.isPermanentlyClosed, !hours.isTemporarilyClosed else { continue }
            let zone = place.timezone.flatMap(TimeZone.init(identifier:)) ?? .current
            let open = hours.isOpen24_7 ? [WantToGoPlace.Span(start: now.addingTimeInterval(-3600), end: now.addingTimeInterval(8 * 86_400))]
                : WantToGo.spans(hours.regularHours.map { ($0.day, $0.open, $0.close) }, timeZone: zone, from: now)
            guard !open.isEmpty else { continue }
            let photo = await savePhoto(PlaceDetails.galleryPhotos(place).first?.url, name: "want-to-go-\(bookmark.id).jpg")
            places.append(WantToGoPlace(id: bookmark.id, name: bookmark.name, path: RouteParser.path(for: route), coordinates: point,
                                        photo: photo, open: open))
        }
        feed.wantToGoList = CollectionDisplay.title(list)
        feed.wantToGo = places
        feed.wantToGoAt = now
    }

    /// Friends move: read whenever the app comes back, no more than every 5 minutes. A friend's place is looked up
    /// again only once they've moved.
    private func refreshFriends(_ feed: inout WidgetFeed, now: Date = .now) async {
        if let at = feed.friendsAt, now.timeIntervalSince(at) < Self.friendsMaxAge { return }
        let store = FriendLocationsStore.shared
        await store.hydrate()
        await store.fetch()
        let server = AccountScope.shared.current?.server
        let previous = Dictionary(feed.friends.map { ($0.handle, $0) }, uniquingKeysWith: { a, _ in a })
        var friends: [WidgetFriend] = []
        for entry in store.locations.values {
            let point = Coordinates(lat: entry.location.lat, lng: entry.location.lng)
            let before = previous[entry.friendHandle]
            var place = before.flatMap { $0.coordinates.meters(to: point) < Self.friendMoved ? $0.place : nil }
            if place == nil, let found = (try? await PlaceService.shared.reverseGeocode(point)) ?? nil {
                place = found.address?.value.neighborhood?.nilIfEmpty ?? found.address?.value.locality
            }
            let friend = FriendsStore.shared.friend(handle: entry.friendHandle)
            var avatar = before?.avatar
            if avatar == nil { avatar = await saveAvatar(friend?.pictureURL(server: server), handle: entry.friendHandle) }
            friends.append(WidgetFriend(handle: entry.friendHandle, name: entry.displayName, initials: Friendship.initials(entry.displayName),
                                        color: ThemeColor.hex(PeopleColor.name(for: entry.friendHandle)), avatar: avatar,
                                        coordinates: point, updatedAt: entry.updatedAt, place: place))
        }
        feed.friends = friends.sorted { $0.name < $1.name }
        feed.friendsAt = now
    }

    /// The week so far against the last, from two weeks of timeline; at most hourly.
    private func refreshWeek(_ feed: inout WidgetFeed, now: Date = .now) async {
        if let at = feed.weekAt, now.timeIntervalSince(at) < 3600 { return }
        guard let credentials = IntegrationsStore.shared.dawarichCredentials() else {
            feed.week = nil
            return
        }
        let start = Calendar.current.date(byAdding: .day, value: -7, to: YourWeek.weekStart(now)) ?? now
        let range = TimelineRange(start: start, end: now)
        guard let history = try? await TimelineService.shared.history(range: range, stats: range, timezone: TimeZone.current.identifier,
                                                                      credentials: credentials) else { return }
        let entries = history.entries.compactMap { entry -> WeekEntry? in
            switch entry {
            case .segment(let s): ISODate.parse(s.startTime).map { .segment(mode: s.mode, start: $0, meters: s.distance) }
            case .stop(let s): ISODate.parse(s.startTime).map { .stop(s.coordinate, start: $0) }
            }
        }
        var week = YourWeek.summary(entries, now: now)
        week.colors = [.walking: TravelModeColors.color("walking"), .cycling: TravelModeColors.color("cycling"),
                       .transit: TravelModeColors.color("transit"), .driving: TravelModeColors.color("driving")]
        feed.week = week
        feed.weekAt = now
    }

    private func saveAvatar(_ url: URL?, handle: String) async -> String? {
        await savePhoto(url?.absoluteString, name: "friend-\(handle).jpg", side: Self.avatarSide)
    }

    /// A widget-sized copy of the photo in the App Group; widgets can't load from the network.
    private func savePhoto(_ url: String?, name: String, side: CGFloat = photoSide) async -> String? {
        guard let url = url.flatMap(URL.init(string:)), let (data, _) = try? await URLSession.shared.data(from: url),
              let image = UIImage(data: data) else { return nil }
        let scale = min(1, side / max(image.size.width, image.size.height))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let jpeg = UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.8) { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
        try? AppGroup.write(jpeg, to: name)
        return name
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
