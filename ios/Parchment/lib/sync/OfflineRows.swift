import Foundation

/// Port of `lib/sync/offline-rows.ts`.
nonisolated enum OfflineRows {
    /// The server's list, with rows created offline (and not in it yet) kept in front.
    static func keep<Row>(_ current: [Row], _ next: [Row], id: (Row) -> String) -> [Row] {
        let nextIds = Set(next.map(id))
        return current.filter { OfflineId.isOffline(id($0)) && !nextIds.contains(id($0)) } + next
    }

    /// Puts the server's row where the offline one was, dropping a copy a replayed create already added.
    static func replace<Row>(_ rows: [Row], offlineId: String, with row: Row, id: (Row) -> String) -> [Row] {
        var rest = rows.filter { id($0) != id(row) }
        guard let index = rest.firstIndex(where: { id($0) == offlineId }) else { return [row] + rest }
        rest[index] = row
        return rest
    }
}
