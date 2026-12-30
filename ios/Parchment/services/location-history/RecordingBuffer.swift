import Foundation
import GRDB
import ParchmentKit

/// `recording_points`: kept points as Overland features, each sealed by the account's vault, until a batch takes them.
nonisolated struct RecordingBuffer: Sendable {
    let database: AccountDatabase
    let vault: LocalVault

    init(_ account: AccountSession) {
        database = account.database
        vault = account.vault
    }

    init(database: AccountDatabase, vault: LocalVault) {
        self.database = database
        self.vault = vault
    }

    /// One transaction per delivery. Returns how many old points retention dropped.
    @discardableResult
    func append(_ features: [(recordedAt: Date, feature: JSONValue)], now: Date = .now) async throws -> Int {
        guard !features.isEmpty else { return 0 }
        let vault = vault
        return try await database.pool.write { db in
            for item in features {
                try db.execute(sql: "INSERT INTO recording_points (recorded_at, point) VALUES (?, ?)",
                               arguments: [item.recordedAt.millisecondsSince1970, Data()])
                let seq = db.lastInsertedRowID
                let sealed = try vault.seal(Data(JSONText.string(item.feature).utf8), recordId: "recording_points:\(seq)")
                try db.execute(sql: "UPDATE recording_points SET point = ? WHERE seq = ?", arguments: [sealed, seq])
            }
            let cutoff = now.addingTimeInterval(-Double(RecordingUpload.retentionDays) * 86_400).millisecondsSince1970
            try db.execute(sql: "DELETE FROM recording_points WHERE recorded_at < ?", arguments: [cutoff])
            var dropped = db.changesCount
            try db.execute(sql: """
                DELETE FROM recording_points WHERE seq NOT IN (SELECT seq FROM recording_points ORDER BY seq DESC LIMIT ?)
                """, arguments: [RecordingUpload.retentionPoints])
            dropped += db.changesCount
            return dropped
        }
    }

    func count() async throws -> Int {
        try await database.pool.read { try Int.fetchOne($0, sql: "SELECT COUNT(*) FROM recording_points") ?? 0 }
    }

    func oldest() async throws -> Date? {
        try await database.pool.read { db in
            try Int64.fetchOne(db, sql: "SELECT MIN(recorded_at) FROM recording_points").map(Date.init(millisecondsSince1970:))
        }
    }

    /// Up to 500 of the oldest points and the last one's `seq`. The caller queues them, then drops them: a crash in
    /// between sends the batch twice, which Dawarich ignores. Rows that won't open are skipped.
    func oldestBatch(limit: Int = RecordingUpload.batchSize) async throws -> (through: Int64, features: [JSONValue])? {
        let vault = vault
        return try await database.pool.read { db in
            let rows = try Row.fetchAll(db, sql: "SELECT seq, point FROM recording_points ORDER BY seq LIMIT ?", arguments: [limit])
            guard let last = rows.last?["seq"] as Int64? else { return nil }
            let features = rows.compactMap { row -> JSONValue? in
                let seq: Int64 = row["seq"]
                guard let data = try? vault.open(row["point"], recordId: "recording_points:\(seq)") else { return nil }
                return try? JSONValue(text: String(decoding: data, as: UTF8.self))
            }
            return (last, features)
        }
    }

    func drop(through seq: Int64) async throws {
        try await database.pool.write { try $0.execute(sql: "DELETE FROM recording_points WHERE seq <= ?", arguments: [seq]) }
    }

    func clear() async throws {
        try await database.pool.write { try $0.execute(sql: "DELETE FROM recording_points") }
    }
}
