import Foundation

/// The optimistic write (`setArchived` in `archive.service.ts`): change memory first, send, and put the
/// snapshot back if the server refuses. Every optimistic write rolls back the same way through here.
func optimisticWrite<Snapshot, Response>(
    snapshot: () -> Snapshot,
    apply: () -> Void,
    request: () async throws -> Response,
    restore: (Snapshot) -> Void
) async throws -> Response {
    let saved = snapshot()
    apply()
    do {
        return try await request()
    } catch {
        restore(saved)
        throw error
    }
}
