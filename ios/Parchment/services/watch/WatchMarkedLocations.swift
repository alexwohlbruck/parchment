import Foundation
import ParchmentKit

/// Saves the watch's marked locations (31n) into a private, end-to-end encrypted *Marked locations* collection, so they
/// sync to the user's devices and the server never sees where they are.
@MainActor
enum WatchMarkedLocations {
    static let scheme = CollectionScheme.userE2ee
    private static let collectionIdKey = "watch.markedLocations.collectionId"

    static var metadata: CollectionMetadata {
        CollectionMetadata(name: t("watch.map.markedLocations"), icon: "flag", iconPack: "lucide", iconColor: "#F43F5E")
    }

    static func point(_ marked: MarkedLocation) -> CollectionPoint {
        CollectionPoint(json: .object([
            "externalIds": .object([:]), "name": .string(t("watch.map.marked")), "lat": .number(marked.lat), "lng": .number(marked.lng),
            "icon": .string("flag"), "iconPack": .string("lucide"), "iconColor": .string("#F43F5E"),
        ]))
    }

    static func save(_ marked: MarkedLocation, collections: CollectionsStore = .shared, points: PrivatePointsStore = .shared,
                     defaults: UserDefaults = .standard) async -> WatchReply {
        guard collections.hasFetched else { return .error(.failed) }
        do {
            let collection: Collection
            if let id = defaults.string(forKey: collectionIdKey), let kept = collections.byId[id], kept.isPrivate {
                collection = kept
            } else {
                collection = try await collections.create(metadata, scheme: scheme)
                defaults.set(collection.id, forKey: collectionIdKey)
            }
            _ = try await points.add(point(marked), to: collection)
            return .ok
        } catch {
            return .error(.failed)
        }
    }
}
