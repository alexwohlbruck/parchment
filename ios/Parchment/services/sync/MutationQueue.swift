import Foundation
import GRDB
import OSLog
import ParchmentKit

/// Port of `sync.store.ts`'s engine: queued writes in the account database, replayed one at a time,
/// oldest first, while online.
final class MutationQueue {
    private(set) var entries: [QueuedMutation] = []
    private(set) var isFlushing = false
    /// After every change, for the store the UI reads.
    var onChange: (() -> Void)?

    private var idMap: [String: String] = [:]
    private var stopped = false
    /// A flush asked for while one was running; the running one goes round again.
    private var flushRequested = false
    private let database: AccountDatabase
    private let vault: LocalVault
    private let registry: MutationRegistry
    private let isOffline: () -> Bool
    private let now: () -> Date
    private let log = Logger(subsystem: "app.parchment", category: "sync")

    private init(database: AccountDatabase, vault: LocalVault, registry: MutationRegistry,
                 isOffline: @escaping () -> Bool, now: @escaping () -> Date) {
        self.database = database
        self.vault = vault
        self.registry = registry
        self.isOffline = isOffline
        self.now = now
    }

    /// Entries left `syncing` by a killed launch go back to `pending`: a request that did land replays
    /// idempotently. An entry that won't open is dropped.
    static func open(_ account: AccountSession, registry: MutationRegistry = .shared,
                     isOffline: @escaping () -> Bool = { ConnectivityService.shared.isOffline },
                     now: @escaping () -> Date = Date.init) async throws -> MutationQueue {
        let queue = MutationQueue(database: account.database, vault: account.vault, registry: registry, isOffline: isOffline, now: now)
        try await queue.load()
        return queue
    }

    /// The account closed: finish nothing more.
    func stop() {
        stopped = true
    }

    var hasPending: Bool { entries.contains { $0.status == .pending } }

    // MARK: writing

    /// The caller has already applied the optimistic change. Returns once the entry is on disk.
    @discardableResult
    func enqueue(_ type: String, payload: JSONValue, label: String) async throws -> String {
        let entry = QueuedMutation(id: UUID().uuidString.lowercased(), type: type, key: nil, payload: payload, label: label,
                                   createdAt: now().millisecondsSince1970, attempts: 0, status: .pending)
        try await insert(entry)
        flushIfOnline()
        return entry.id
    }

    /// Repeated saves of the same thing (`key`) keep one pending entry, carrying the latest payload.
    @discardableResult
    func enqueueLatest(_ type: String, key: String, payload: JSONValue, label: String) async throws -> String {
        guard var existing = entries.first(where: { $0.key == key && $0.status == .pending }) else {
            let entry = QueuedMutation(id: UUID().uuidString.lowercased(), type: type, key: key, payload: payload, label: label,
                                       createdAt: now().millisecondsSince1970, attempts: 0, status: .pending)
            try await insert(entry)
            flushIfOnline()
            return entry.id
        }
        existing.payload = payload
        existing.label = label
        existing.createdAt = now().millisecondsSince1970
        try await save(existing)
        flushIfOnline()
        return existing.id
    }

    /// Undoes the optimistic change and drops the entry; not while it's syncing.
    func cancel(_ id: String) async {
        guard let entry = entries.first(where: { $0.id == id }), entry.status != .syncing else { return }
        rollback(entry)
        await remove(id)
    }

    func retry(_ id: String) async {
        guard var entry = entries.first(where: { $0.id == id }) else { return }
        entry.status = .pending
        entry.error = nil
        try? await save(entry)
        flushIfOnline()
    }

    func dismiss(_ id: String) async {
        await remove(id)
    }

    /// Whether a write still waiting names this entity, by the payload's `id` or `tempId`.
    func hasPendingFor(_ entityId: String) -> Bool {
        entries.contains { entry in
            entry.status != .failed && (entry.payload["id"]?.stringValue == entityId || entry.payload["tempId"]?.stringValue == entityId)
        }
    }

    /// Drops a create that never reached the server, so deleting its row offline leaves nothing to replay.
    func cancelPendingCreate(_ type: String, entityId: String) async -> Bool {
        guard let entry = entries.first(where: { $0.type == type && $0.status != .syncing && $0.payload["tempId"]?.stringValue == entityId })
        else { return false }
        await remove(entry.id)
        return true
    }

    // MARK: flushing

    /// A retriable failure stops the flush and leaves the entry pending; any other failure marks it
    /// failed, rolls it back, and lets the next one go.
    func flush() async {
        guard !isFlushing else {
            flushRequested = true
            return
        }
        isFlushing = true
        onChange?()
        defer {
            isFlushing = false
            onChange?()
        }
        repeat {
            flushRequested = false
            guard await drain() else { return }
        } while flushRequested
    }

    /// One pass over the pending entries. False when a retriable failure says to stop until later.
    private func drain() async -> Bool {
        var skipped = Set<String>()
        while !isOffline(), !stopped {
            guard var entry = entries.first(where: { $0.status == .pending && !skipped.contains($0.id) }) else { break }
            guard let handler = registry.handler(for: entry.type) else {
                log.warning("no handler for queued \(entry.type, privacy: .public)")
                skipped.insert(entry.id)
                continue
            }
            entry.status = .syncing
            entry.attempts += 1
            try? await save(entry)
            do {
                try await handler.execute(entry.payload, context)
                guard !stopped else { return false }
                await remove(entry.id)
            } catch {
                guard !stopped else { return false }
                if error.networkErrorKind.isRetriable {
                    entry.status = .pending
                    try? await save(entry)
                    return false
                }
                log.error("queued \(entry.type, privacy: .public) failed: \(String(describing: error), privacy: .public)")
                entry.status = .failed
                entry.error = (error as? ApiError)?.message
                try? await save(entry)
                rollback(entry)
            }
        }
        return true
    }

    private var context: MutationContext {
        MutationContext(
            resolveId: { [weak self] id in self?.idMap[id] ?? id },
            mapId: { [weak self] tempId, serverId in try await self?.mapId(tempId, serverId) }
        )
    }

    private func flushIfOnline() {
        if !isOffline() { Task { await flush() } }
    }

    private func rollback(_ entry: QueuedMutation) {
        do {
            try registry.handler(for: entry.type)?.rollback?(entry.payload)
        } catch {
            log.error("rollback of \(entry.type, privacy: .public) failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    // MARK: storage

    private struct StoredEntry: Sendable {
        var id: String, type: String, key: String?, envelope: Data, createdAt: Int64, attempts: Int, status: String, error: String?
    }

    private func load() async throws {
        let rows = try await database.pool.write { db in
            try db.execute(sql: "UPDATE mutations SET status = 'pending' WHERE status = 'syncing'")
            return try Row.fetchAll(db, sql: "SELECT * FROM mutations ORDER BY seq").map { row in
                StoredEntry(id: row["id"], type: row["type"], key: row["key"], envelope: row["envelope"], createdAt: row["created_at"],
                            attempts: row["attempts"], status: row["status"], error: row["error"])
            }
        }
        var loaded: [QueuedMutation] = []
        for row in rows {
            guard let sealed = try? vault.open(row.envelope, recordId: "mutations:\(row.id)"),
                  let body = try? JSONValue(data: sealed)
            else {
                log.error("queued \(row.id, privacy: .public) won't open; dropping it")
                try await database.pool.write { try $0.execute(sql: "DELETE FROM mutations WHERE id = ?", arguments: [row.id]) }
                continue
            }
            loaded.append(QueuedMutation(id: row.id, type: row.type, key: row.key, payload: body["payload"] ?? .null,
                                         label: body["label"]?.stringValue ?? "", createdAt: row.createdAt, attempts: row.attempts,
                                         status: MutationStatus(rawValue: row.status) ?? .pending, error: row.error))
        }
        entries = loaded
        let pairs = try await database.pool.read { db in
            try Row.fetchAll(db, sql: "SELECT temp_id, server_id FROM offline_ids").map { ($0["temp_id"] as String, $0["server_id"] as String) }
        }
        idMap = Dictionary(pairs, uniquingKeysWith: { _, last in last })
    }

    private func envelope(_ entry: QueuedMutation) throws -> Data {
        let body = JSONValue.object(["payload": entry.payload, "label": .string(entry.label)])
        return try vault.seal(Data(JSONText.string(body).utf8), recordId: "mutations:\(entry.id)")
    }

    private func insert(_ entry: QueuedMutation) async throws {
        let envelope = try envelope(entry)
        try await database.pool.write { db in
            try db.execute(sql: """
                INSERT INTO mutations (id, type, key, envelope, created_at, attempts, status, error)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, arguments: [entry.id, entry.type, entry.key, envelope, entry.createdAt, entry.attempts, entry.status.rawValue, entry.error])
        }
        entries.append(entry)
        onChange?()
    }

    private func save(_ entry: QueuedMutation) async throws {
        let envelope = try envelope(entry)
        try await database.pool.write { db in
            try db.execute(sql: """
                UPDATE mutations SET envelope = ?, created_at = ?, attempts = ?, status = ?, error = ? WHERE id = ?
                """, arguments: [envelope, entry.createdAt, entry.attempts, entry.status.rawValue, entry.error, entry.id])
        }
        if let index = entries.firstIndex(where: { $0.id == entry.id }) { entries[index] = entry }
        onChange?()
    }

    /// When the queue empties, the offline id map goes with it.
    private func remove(_ id: String) async {
        let emptied = entries.allSatisfy { $0.id == id }
        try? await database.pool.write { db in
            try db.execute(sql: "DELETE FROM mutations WHERE id = ?", arguments: [id])
            if emptied { try db.execute(sql: "DELETE FROM offline_ids") }
        }
        entries.removeAll { $0.id == id }
        if entries.isEmpty { idMap = [:] }
        onChange?()
    }

    private func mapId(_ tempId: String, _ serverId: String) async throws {
        try await database.pool.write { db in
            try db.execute(sql: "INSERT OR REPLACE INTO offline_ids (temp_id, server_id) VALUES (?, ?)", arguments: [tempId, serverId])
        }
        idMap[tempId] = serverId
    }
}
