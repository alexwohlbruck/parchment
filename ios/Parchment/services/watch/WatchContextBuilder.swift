import Foundation
import ParchmentKit

/// The watch's context from what the widgets already know (the App Group snapshot and feed) plus the account, recents
/// and friends' decrypted positions. It takes only names, points and settings: nothing encrypted and no keys.
nonisolated enum WatchContextBuilder {
    /// A friend's decrypted position, as `FriendLocationsStore` holds it.
    struct FriendInput {
        var handle: String
        var name: String
        var coordinates: Coordinates
        var accuracy: Double?
        var updatedAt: Date
        var battery: Double?
    }

    struct Inputs {
        var snapshot: PlatformSnapshot
        var handle: String
        var displayName: String?
        var language: String
        var recents: [RecentPlaceEntry] = []
        var tripMemory = TripMemory()
        var phoneLocation: Coordinates?
        var haptics = true
        var leaveBy = false
        var friends: [FriendInput] = []
        /// The widgets' friends, for each one's place name and picture.
        var known: [WidgetFriend] = []
        var trips: [LeaveByDestination] = []
        var offlineAreas: [WatchOfflineArea] = []
    }

    /// Further than this from where their place was named, a friend's place name is dropped rather than shown wrong.
    static let placeRadius: Double = 300

    static func make(_ inputs: Inputs, now: Date = .now) -> WatchContext {
        let snapshot = inputs.snapshot
        let frequentIds = Set(snapshot.frequents.map(\.id))
        let context = WatchContext(
            account: .init(handle: inputs.handle, displayName: inputs.displayName, server: snapshot.server),
            settings: .init(units: snapshot.units, language: inputs.language, mode: snapshot.mode, haptics: inputs.haptics, leaveBy: inputs.leaveBy),
            frequents: snapshot.frequents.map { frequent in
                WatchContext.Place(id: frequent.id, kind: WatchContext.Place.Kind(rawValue: frequent.type) ?? .custom, name: frequent.name,
                                   coordinates: frequent.coordinates, path: frequent.path)
            },
            favourites: snapshot.places.filter { !frequentIds.contains($0.id) }.map { place in
                WatchContext.Place(id: place.id, kind: .saved, name: place.name, subtitle: place.address ?? place.collections.first,
                                   coordinates: place.coordinates, path: place.path)
            },
            savedStops: snapshot.stops.map { WatchContext.Stop(id: $0.id, name: $0.name, coordinates: $0.coordinates) },
            recents: inputs.recents.compactMap { entry in
                guard !entry.isTransitLine, let coordinates = entry.coordinates else { return nil }
                return WatchContext.Recent(kind: .place, title: entry.title, subtitle: entry.subtitle, coordinates: coordinates)
            },
            friends: friends(inputs.friends, known: inputs.known, here: inputs.phoneLocation, now: now),
            tripMemory: inputs.tripMemory,
            upcomingTrips: inputs.trips,
            phoneLocation: inputs.phoneLocation,
            offlineAreas: Array(inputs.offlineAreas.prefix(WatchContext.maxOfflineAreas)),
            sentAt: now
        )
        return WatchContextTrim.trimmed(context)
    }

    /// Nearest first, as the watch lists them, so trimming drops the farthest.
    static func friends(_ inputs: [FriendInput], known: [WidgetFriend], here: Coordinates?, now: Date) -> [WatchContext.Friend] {
        let known = Dictionary(known.map { ($0.handle, $0) }, uniquingKeysWith: { a, _ in a })
        let friends = inputs.map { input in
            let widget = known[input.handle]
            let place = widget.flatMap { $0.coordinates.meters(to: input.coordinates) <= placeRadius ? $0.place : nil }
            return WatchContext.Friend(handle: input.handle, name: input.name, coordinates: input.coordinates, accuracy: input.accuracy,
                                       updatedAt: input.updatedAt, place: place, battery: input.battery,
                                       avatar: widget?.avatar == nil ? nil : WatchImage.avatarKey(input.handle))
        }
        return FriendsNearby.ordered(friends, here: here, now: now, at: \.coordinates, seen: \.updatedAt).map(\.0)
    }
}
