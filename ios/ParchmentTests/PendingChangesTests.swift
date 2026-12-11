import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// 21e: when a write queues instead of calling the server, and how the chip reads.
@MainActor
struct PendingChangesTests {
    private func run(offline: Bool, failing error: Error?) async throws -> String {
        let store = SyncStore(isOffline: { offline })
        return try await store.queueing {
            if let error { throw error }
            return "online"
        } offline: {
            "queued"
        }
    }

    @Test func queuesWithoutCallingWhileOffline() async throws {
        #expect(try await run(offline: true, failing: nil) == "queued")
    }

    @Test func queuesWhenTheCallDiesOnTheNetwork() async throws {
        for kind in [NetworkErrorKind.offline, .unreachable, .timeout] {
            #expect(try await run(offline: false, failing: ApiError.network(kind, nil)) == "queued")
        }
    }

    @Test func throwsAnyOtherFailure() async {
        await #expect(throws: ApiError.self) { try await run(offline: false, failing: ApiError.status(400, message: "Nope")) }
        await #expect(throws: ApiError.self) { try await run(offline: false, failing: ApiError.network(.server, nil)) }
    }

    @Test func callsTheServerWhenOnline() async throws {
        #expect(try await run(offline: false, failing: nil) == "online")
    }

    @Test func labelsTheChipByConnection() {
        let store = SyncStore(isOffline: { false })
        #expect(store.chipLabel(status: .offline) == String(localized: "offline.badge"))
        #expect(store.chipLabel(status: .reconnecting) == String(localized: "offline.reconnecting"))
        #expect(store.chipLabel(status: .online) == String(localized: "offline.sync.title"))
    }
}
