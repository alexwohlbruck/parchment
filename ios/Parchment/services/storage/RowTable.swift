import Foundation
import GRDB
import ParchmentKit

/// A server row as an entity table keeps it: the JSON object as received, plus the indexed copies of its
/// fields (`archived_at`, `updated_at`, …) the table sorts and filters by.
nonisolated struct StoredRow: Equatable, Sendable {
    var id: String
    var row: JSONValue
    /// Column name to value, for every column besides `id`, `position` and `row`.
    var columns: [String: String?] = [:]
}

/// The one helper every entity repository uses, so none hand-writes these queries again.
nonisolated struct RowTable: Sendable {
    let database: AccountDatabase
    let name: String
    /// The table's indexed columns, other than `id`, `position` and `row`.
    let columns: [String]

    /// In `position` order. A row whose JSON no longer parses is skipped.
    func load() async throws -> [StoredRow] {
        let columns = columns
        return try await database.pool.read { db in
            try Row.fetchAll(db, sql: "SELECT * FROM \(name) ORDER BY position, id").compactMap { record in
                guard let text: String = record["row"], let row = try? JSONValue(text: text) else { return nil }
                return StoredRow(id: record["id"], row: row,
                                 columns: Dictionary(uniqueKeysWithValues: columns.map { ($0, record[$0] as String?) }))
            }
        }
    }

    /// The server's list, in one transaction. Rows created offline that the list doesn't have yet are
    /// kept in front, with negative positions (`keepOfflineRows`).
    func replaceAll(_ rows: [StoredRow]) async throws {
        try await database.pool.write { db in
            let incoming = Set(rows.map(\.id))
            let pending = try String.fetchAll(db, sql: "SELECT id FROM \(name) WHERE id LIKE ? ORDER BY position",
                                              arguments: ["\(OfflineId.prefix)%"])
                .filter { !incoming.contains($0) }
            try db.execute(sql: "DELETE FROM \(name) WHERE id NOT IN (\(pending.map { _ in "?" }.joined(separator: ",")))",
                           arguments: StatementArguments(pending))
            for (index, id) in pending.enumerated() {
                try db.execute(sql: "UPDATE \(name) SET position = ? WHERE id = ?", arguments: [index - pending.count, id])
            }
            for (index, row) in rows.enumerated() { try insert(row, position: index, db) }
        }
    }

    /// Keeps the row's position, or puts a new row first.
    func upsert(_ row: StoredRow) async throws {
        try await database.pool.write { db in
            try insert(row, position: try position(of: row.id, db) ?? firstPosition(db), db)
        }
    }

    /// A no-op when the row is missing.
    func remove(_ id: String) async throws {
        try await database.pool.write { try $0.execute(sql: "DELETE FROM \(name) WHERE id = ?", arguments: [id]) }
    }

    /// The server's row takes the offline one's place, dropping a copy a replayed create already added
    /// (`replaceOfflineRow`).
    func replaceOffline(_ offlineId: String, with row: StoredRow) async throws {
        try await database.pool.write { db in
            let position = try position(of: offlineId, db)
            try db.execute(sql: "DELETE FROM \(name) WHERE id IN (?, ?)", arguments: [offlineId, row.id])
            try insert(row, position: position ?? firstPosition(db), db)
        }
    }

    private func insert(_ row: StoredRow, position: Int, _ db: Database) throws {
        let names = ["id", "position", "row"] + columns
        let values: [DatabaseValueConvertible?] = [row.id, position, JSONText.string(row.row)] + columns.map { row.columns[$0] ?? nil }
        try db.execute(sql: "INSERT OR REPLACE INTO \(name) (\(names.joined(separator: ","))) VALUES (\(names.map { _ in "?" }.joined(separator: ",")))",
                       arguments: StatementArguments(values))
    }

    private func position(of id: String, _ db: Database) throws -> Int? {
        try Int.fetchOne(db, sql: "SELECT position FROM \(name) WHERE id = ?", arguments: [id])
    }

    private func firstPosition(_ db: Database) throws -> Int {
        (try Int.fetchOne(db, sql: "SELECT MIN(position) FROM \(name)") ?? 0) - 1
    }
}
