import Foundation
import ParchmentKit

/// The watch's context from what the widgets already know (the App Group snapshot) plus the account and recents. It
/// takes only names, points and settings: nothing encrypted and no keys.
nonisolated enum WatchContextBuilder {
    struct Inputs {
        var snapshot: PlatformSnapshot
        var handle: String
        var displayName: String?
        var language: String
        var recents: [RecentPlaceEntry] = []
        var tripMemory = TripMemory()
        var phoneLocation: Coordinates?
        var haptics = true
    }

    static func make(_ inputs: Inputs, now: Date = .now) -> WatchContext {
        let snapshot = inputs.snapshot
        let frequentIds = Set(snapshot.frequents.map(\.id))
        let context = WatchContext(
            account: .init(handle: inputs.handle, displayName: inputs.displayName, server: snapshot.server),
            settings: .init(units: snapshot.units, language: inputs.language, mode: snapshot.mode, haptics: inputs.haptics),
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
            tripMemory: inputs.tripMemory,
            phoneLocation: inputs.phoneLocation,
            sentAt: now
        )
        return WatchContextTrim.trimmed(context)
    }
}
