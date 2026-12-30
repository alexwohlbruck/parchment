import Foundation
import ParchmentKit

nonisolated enum MutationStatus: String, Sendable {
    case pending, syncing, failed
}

/// A queued write (`QueuedMutation`). The payload and label are sealed by the vault on disk.
nonisolated struct QueuedMutation: Equatable, Identifiable, Sendable {
    var id: String
    var type: String
    var key: String?
    var payload: JSONValue
    var label: String
    /// Epoch milliseconds.
    var createdAt: Int64
    var attempts: Int
    var status: MutationStatus
    var error: String?
}

/// Lets a replay use the server id a create got after the entries behind it were queued.
struct MutationContext {
    /// The server id mapped to an offline id, or the id itself.
    var resolveId: (String) -> String
    var mapId: (_ tempId: String, _ serverId: String) async throws -> Void
}

/// Replays one type of write. `rollback` undoes the optimistic change when the server refuses it.
struct MutationHandler {
    var execute: (JSONValue, MutationContext) async throws -> Void
    var rollback: ((JSONValue) throws -> Void)?
}

/// Every handler registers at app start (`mutation-handlers.ts`), so an entry from an earlier launch
/// always finds its own.
final class MutationRegistry {
    static let shared = MutationRegistry()

    private var handlers: [String: MutationHandler] = [:]

    func register(_ type: String, _ handler: MutationHandler) {
        handlers[type] = handler
    }

    func handler(for type: String) -> MutationHandler? {
        handlers[type]
    }
}
