import Foundation
import GRDB
@testable import Parchment
@testable import ParchmentKit
import Testing

struct OfflineRowsTests {
    private struct Row: Equatable { var id: String; var name: String }
    private func row(_ id: String, _ name: String? = nil) -> Row { Row(id: id, name: name ?? id) }

    @Test func keepsRowsCreatedOfflineAheadOfTheServerList() {
        #expect(OfflineRows.keep([row("offline-1"), row("a")], [row("a"), row("b")], id: \.id).map(\.id) == ["offline-1", "a", "b"])
    }

    @Test func dropsServerRowsTheNewListNoLongerHas() {
        #expect(OfflineRows.keep([row("gone")], [row("a")], id: \.id).map(\.id) == ["a"])
    }

    @Test func putsTheServerRowWhereTheOfflineOneWas() {
        #expect(OfflineRows.replace([row("a"), row("offline-1"), row("b")], offlineId: "offline-1", with: row("s1"), id: \.id).map(\.id)
            == ["a", "s1", "b"])
    }

    @Test func dropsTheCopyAReplayedCreateAlreadyAdded() {
        #expect(OfflineRows.replace([row("s1", "early"), row("offline-1")], offlineId: "offline-1", with: row("s1", "final"), id: \.id)
            == [row("s1", "final")])
    }

    @Test func addsTheRowInFrontWhenTheOfflineOneIsGone() {
        #expect(OfflineRows.replace([row("a")], offlineId: "offline-1", with: row("s1"), id: \.id).map(\.id) == ["s1", "a"])
    }

    @Test func offlineIdsAreRecognised() {
        let id = OfflineId.make()
        #expect(OfflineId.isOffline(id))
        #expect(id.count == "offline-".count + 36)
        #expect(!OfflineId.isOffline("65f0c0ffee"))
    }
}

/// Ports of `sync.store.test.ts`, over the account database.
@MainActor
struct MutationQueueTests {
    private let registry = MutationRegistry()
    private let secure = MemorySecureStore()
    private let paths = temporaryPaths()
    private let offline = Flag(true)

    final class Flag { var value: Bool; init(_ value: Bool) { self.value = value } }

    private func account() throws -> AccountSession {
        let database = try AccountDatabase.open(at: paths.accountDatabase("q"))
        return AccountSession(server: URL(string: "https://api.parchment.app")!, userId: "u", database: database,
                              vault: LocalVault.open(accountId: "q", secure: secure), generation: 0)
    }

    private func queue() async throws -> MutationQueue {
        let offline = offline
        return try await MutationQueue.open(try account(), registry: registry, isOffline: { offline.value })
    }

    private func online(_ queue: MutationQueue) async {
        offline.value = false
        await queue.flush()
    }

    private func register(_ type: String, rollback: ((JSONValue) throws -> Void)? = nil,
                          _ execute: @escaping (JSONValue, MutationContext) async throws -> Void) {
        registry.register(type, MutationHandler(execute: execute, rollback: rollback))
    }

    @Test func replaysInOrderOnceOnline() async throws {
        var calls: [String] = []
        register("t") { payload, _ in calls.append(payload["step"]!.stringValue!) }
        let queue = try await queue()
        try await queue.enqueue("t", payload: .object(["step": .string("a")]), label: "A")
        try await queue.enqueue("t", payload: .object(["step": .string("b")]), label: "B")
        #expect(queue.entries.count == 2)
        await online(queue)
        #expect(calls == ["a", "b"])
        #expect(queue.entries.isEmpty)
    }

    @Test func anEntryQueuedDuringAFlushStillReplays() async throws {
        var executed: [String] = []
        let queue = try await queue()
        register("t") { payload, _ in
            executed.append(payload.stringValue!)
            if payload == .string("first") { try await queue.enqueue("t", payload: .string("second"), label: "B") }
        }
        try await queue.enqueue("t", payload: .string("first"), label: "A")
        await online(queue)
        #expect(executed == ["first", "second"])
        #expect(queue.entries.isEmpty)
    }

    @Test func aRetriableFailureLeavesTheEntryPending() async throws {
        register("t") { _, _ in throw ApiError.network(.timeout, .timedOut) }
        let queue = try await queue()
        try await queue.enqueue("t", payload: .null, label: "A")
        await online(queue)
        #expect(queue.entries.map(\.status) == [.pending])
        #expect(queue.entries[0].attempts == 1)
    }

    @Test func aDefinitiveFailureRollsBackAndMarksItFailed() async throws {
        var rolledBack: JSONValue?
        register("t", rollback: { rolledBack = $0 }) { _, _ in throw ApiError.status(400, message: "Bad") }
        let queue = try await queue()
        try await queue.enqueue("t", payload: .object(["x": .number(1)]), label: "A")
        await online(queue)
        #expect(rolledBack == .object(["x": .number(1)]))
        #expect(queue.entries.map(\.status) == [.failed])
        #expect(queue.entries[0].error == "Bad")
    }

    @Test func aFailedEntryKeepsLaterEntriesFlowing() async throws {
        var executed = false
        register("bad") { _, _ in throw ApiError.status(400, message: nil) }
        register("good") { _, _ in executed = true }
        let queue = try await queue()
        try await queue.enqueue("bad", payload: .null, label: "bad")
        try await queue.enqueue("good", payload: .null, label: "good")
        await online(queue)
        #expect(executed)
        #expect(queue.entries.map(\.type) == ["bad"])
    }

    @Test func cancelRollsBackAndRemoves() async throws {
        var rolledBack: JSONValue?
        register("t", rollback: { rolledBack = $0 }) { _, _ in }
        let queue = try await queue()
        let id = try await queue.enqueue("t", payload: .object(["x": .number(2)]), label: "A")
        await queue.cancel(id)
        #expect(rolledBack == .object(["x": .number(2)]))
        #expect(queue.entries.isEmpty)
    }

    @Test func retryReplaysAFailedEntry() async throws {
        var attempts = 0
        register("t") { _, _ in
            attempts += 1
            if attempts == 1 { throw ApiError.status(400, message: nil) }
        }
        let queue = try await queue()
        let id = try await queue.enqueue("t", payload: .null, label: "A")
        await online(queue)
        #expect(queue.entries.map(\.status) == [.failed])
        await queue.retry(id)
        while queue.isFlushing || queue.hasPending { await settle() }
        #expect(queue.entries.isEmpty)
    }

    @Test func tempIdsMapToServerIdsAcrossEntries() async throws {
        var seen: [String] = []
        register("create") { payload, context in try await context.mapId(payload["tempId"]!.stringValue!, "server-1") }
        register("update") { payload, context in seen.append(context.resolveId(payload["id"]!.stringValue!)) }
        let queue = try await queue()
        try await queue.enqueue("create", payload: .object(["tempId": .string("offline-abc")]), label: "create")
        try await queue.enqueue("update", payload: .object(["id": .string("offline-abc")]), label: "update")
        await online(queue)
        #expect(seen == ["server-1"])
        #expect(try await account().database.pool.read { try Int.fetchOne($0, sql: "SELECT COUNT(*) FROM offline_ids") } == 0)
    }

    @Test func entriesSurviveARelaunchSealed() async throws {
        let queue = try await queue()
        try await queue.enqueue("t", payload: .object(["name": .string("Fixture Bakery")]), label: "Save Fixture Bakery")
        let reloaded = try await self.queue()
        #expect(reloaded.entries.map(\.label) == ["Save Fixture Bakery"])
        #expect(reloaded.entries[0].payload["name"] == .string("Fixture Bakery"))

        let envelopes = try await account().database.pool.read { try Data.fetchAll($0, sql: "SELECT envelope FROM mutations") }
        #expect(!envelopes.contains { String(decoding: $0, as: UTF8.self).contains("Fixture") })
    }

    @Test func interruptedSyncingEntriesResumeAsPending() async throws {
        let queue = try await queue()
        try await queue.enqueue("t", payload: .null, label: "A")
        try await account().database.pool.write { try $0.execute(sql: "UPDATE mutations SET status = 'syncing'") }
        #expect(try await self.queue().entries.map(\.status) == [.pending])
    }

    @Test func entriesThatWontOpenAreDropped() async throws {
        let queue = try await queue()
        try await queue.enqueue("t", payload: .null, label: "A")
        LocalVault.deleteKey(accountId: "q", secure: secure)
        #expect(try await self.queue().entries.isEmpty)
    }

    @Test func enqueueLatestCoalescesSavesOfTheSameThing() async throws {
        var executed: [String] = []
        register("t") { payload, _ in executed.append(payload["body"]!.stringValue!) }
        let queue = try await queue()
        for body in ["v1", "v2", "v3"] {
            try await queue.enqueueLatest("t", key: "canvas:1", payload: .object(["body": .string(body)]), label: "Canvas")
        }
        try await queue.enqueueLatest("t", key: "canvas:2", payload: .object(["body": .string("other")]), label: "Canvas")
        #expect(queue.entries.count == 2)
        await online(queue)
        #expect(executed == ["v3", "other"])
    }

    @Test func cancelPendingCreateDropsACreateThatNeverReachedTheServer() async throws {
        register("t") { _, _ in }
        let queue = try await queue()
        try await queue.enqueue("t", payload: .object(["tempId": .string("offline-1")]), label: "Create")
        #expect(queue.hasPendingFor("offline-1"))
        #expect(await queue.cancelPendingCreate("t", entityId: "offline-1"))
        #expect(queue.entries.isEmpty)
        #expect(await queue.cancelPendingCreate("t", entityId: "server-1") == false)
    }

    @Test func keepsEntriesWhoseHandlerThisBuildDoesntKnow() async throws {
        let queue = try await queue()
        try await queue.enqueue("unknown:mutation", payload: .null, label: "Mystery")
        await online(queue)
        #expect(queue.entries.count == 1)
    }
}
