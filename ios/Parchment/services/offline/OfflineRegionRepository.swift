import Foundation
import GRDB
import ParchmentKit

/// The saved areas in the device database's `offline_regions`, each row the area's JSON with any fields this build
/// doesn't know kept as they were.
nonisolated struct OfflineRegionRepository: Sendable {
    let pool: DatabasePool?

    static let shared = OfflineRegionRepository(pool: DeviceSchema.shared)

    func all() async -> [OfflineRegion] {
        guard let pool else { return [] }
        let rows = (try? await pool.read { db in try String.fetchAll(db, sql: "SELECT row FROM offline_regions") }) ?? []
        return rows.compactMap { try? JSONDecoder().decode(OfflineRegion.self, from: Data($0.utf8)) }
    }

    func save(_ region: OfflineRegion) async {
        guard let pool, let encoded = try? JSONValue(data: JSONEncoder().encode(region)) else { return }
        do {
            try await pool.write { db in
                let stored = try String.fetchOne(db, sql: "SELECT row FROM offline_regions WHERE id = ?", arguments: [region.id])
                    .flatMap { try? JSONValue(text: $0) }?.objectValue ?? [:]
                let merged = JSONValue.object(stored.merging(encoded.objectValue ?? [:]) { $1 }
                    .filter { encoded.objectValue?[$0.key] != nil || !Self.known.contains($0.key) })
                try db.execute(sql: "INSERT OR REPLACE INTO offline_regions (id, server, created_at, row) VALUES (?, ?, ?, ?)",
                               arguments: [region.id, region.server, region.createdAt, JSONText.string(merged)])
            }
        } catch {
            AppDatabase.log.error("offline area not saved: \(error.localizedDescription, privacy: .public)")
        }
    }

    func remove(_ id: String) async {
        _ = try? await pool?.write { try $0.execute(sql: "DELETE FROM offline_regions WHERE id = ?", arguments: [id]) }
    }

    /// Optional fields this build writes; one it cleared is dropped rather than kept from the old row.
    private static let known: Set<String> = ["packages", "timetableUntil", "timetableSavedAt", "keepUntil", "estimatedBytes"]
}
