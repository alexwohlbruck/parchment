import Foundation
import ParchmentKit

/// The App Group snapshot from the Library: frequents, saved places and stops by their points and paths, and the
/// collections a place can be saved to.
enum PlatformSnapshotBuilder {
    /// The icons a saved station or stop wears, stamped from its category (`place-icon.ts`).
    static let stopIcons: Set<String> = ["bus", "rail", "rail-light", "rail-metro", "ferry", "Bus", "TrainFront", "TramFront", "Ship"]

    struct Labels: Sendable {
        /// The canonical frequents' names, by type.
        var frequent: @Sendable (FrequentType) -> String
        var collection: @Sendable (Collection) -> String
    }

    static func make(server: URL, userId: String, units: UnitSystem, mode: String?, bookmarks: [Bookmark],
                     collections: [Collection], labels: Labels) -> PlatformSnapshot {
        let byId = Dictionary(collections.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var frequents: [PlatformSnapshot.Frequent] = []
        var places: [PlatformSnapshot.Place] = []
        var stops: [PlatformSnapshot.Stop] = []
        for bookmark in bookmarks {
            guard let point = bookmark.coordinates else { continue }
            let path = path(bookmark, point)
            if let type = bookmark.frequentType {
                let name = type == .custom ? bookmark.name : labels.frequent(type)
                frequents.append(.init(id: bookmark.id, type: type.rawValue, name: name, coordinates: point, path: path))
                continue
            }
            let names = bookmark.collectionIds.compactMap { byId[$0] }.filter { !$0.locked }.map(labels.collection)
            places.append(.init(id: bookmark.id, name: bookmark.name, address: bookmark.address, coordinates: point, path: path, collections: names))
            if stopIcons.contains(bookmark.icon) {
                stops.append(.init(id: bookmark.id, name: bookmark.name, coordinates: point, path: path))
            }
        }
        let order = Frequents.canonical.map(\.rawValue)
        frequents = frequents.stableSorted { (order.firstIndex(of: $0.type) ?? order.count) < (order.firstIndex(of: $1.type) ?? order.count) }
        let saveable = collections.filter { !$0.isArchived && !$0.locked && $0.canWrite }.map { collection in
            let look = CollectionDisplay.icon(collection)
            return PlatformSnapshot.Collection(id: collection.id, name: labels.collection(collection), icon: look.icon ?? "Bookmark",
                                               iconPack: look.iconPack.rawValue, color: look.color, isPrivate: collection.isPrivate)
        }
        return PlatformSnapshot(server: server, userId: userId, units: units, mode: mode, frequents: frequents, places: places,
                                stops: stops, collections: saveable)
    }

    private static func path(_ bookmark: Bookmark, _ point: Coordinates) -> String {
        RouteParser.path(for: PlaceRoute.route(externalIds: bookmark.externalIds) ?? .placeCoords(lat: point.lat, lng: point.lng))
    }
}
