import Foundation
import ParchmentKit

/// Saves what the share extension queued, once the Library has the collection it was meant for. A queued place keeps
/// waiting while its collection hasn't loaded.
@MainActor
enum PendingSharesService {
    private static var committing = false

    static func commit() async {
        let pending = PendingSharesFile.read()
        guard !committing, !pending.isEmpty else { return }
        committing = true
        defer { committing = false }
        let actions = SavedPlaceActions()
        var done = Set<UUID>()
        for share in pending {
            guard let collection = CollectionsStore.shared.collections.first(where: { $0.id == share.collectionId }) else { continue }
            let target = SavedPlaceActions.Target(place: place(share))
            if !actions.collectionIds(for: target).contains(collection.id) { await actions.toggle(collection, for: target) }
            done.insert(share.id)
        }
        PendingSharesFile.remove(done)
    }

    static func place(_ share: PendingShare) -> Place {
        let id = LocalSearch.coordinatePlaceId(share.coordinates.lat, share.coordinates.lng)
        return LocalSearch.place(id: id, name: share.name, at: share.coordinates, externalIds: LocalSearch.externalIds(placeId: id))
    }
}
