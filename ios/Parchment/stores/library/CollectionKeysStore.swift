import Foundation
import Observation

/// `collection-keys.store.ts`: keys to private collections other people shared, opened from their envelopes. Memory
/// only: a key on disk would hand the collection to anyone with the device.
@Observable
final class CollectionKeysStore: AccountScoped {
    static let shared = CollectionKeysStore()

    struct SharedKey: Equatable {
        var key: Data
        var version: Int
    }

    @ObservationIgnored private var keys: [String: SharedKey] = [:]

    func open(_ account: AccountSession) async {}

    func close() {
        keys = [:]
    }

    func get(_ collectionId: String) -> SharedKey? { keys[collectionId] }

    func set(_ collectionId: String, _ key: SharedKey) { keys[collectionId] = key }

    func remove(_ collectionId: String) { keys[collectionId] = nil }
}
