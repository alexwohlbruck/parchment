import Foundation

/// Every queued write type, registered at launch (`mutation-handlers.ts`). Offline maps adds the rest of the
/// Library's; a canvas body's save ships ahead of it so the editor never drops work.
enum MutationHandlers {
    static func registerAll(registry: MutationRegistry = .shared) {
        registry.register("canvas:saveBody", MutationHandler(
            execute: { payload, context in try await CanvasesStore.shared.replaySaveBody(payload, resolveId: context.resolveId) },
            rollback: nil
        ))
        registry.register(LocationRecordingStore.uploadType, MutationHandler(
            execute: { payload, _ in try await LocationRecordingStore.shared.upload(payload) },
            rollback: nil
        ))
        #if DEBUG
        if LaunchOptions.debugMutations { registerDebugEcho(registry) }
        #endif
    }

    #if DEBUG
    /// `--debug-enqueue <n>` queues that many `debug:echo` writes when the account opens, for the queue checks.
    static func enqueueDebugEntries(into sync: SyncStore) {
        let count = LaunchOptions.debugEnqueue
        guard LaunchOptions.debugMutations, count > 0 else { return }
        Task {
            for n in 1...count {
                let payload = JSONValue.object(["n": .number(Double(n)), "name": .string("Fixture Bakery")])
                _ = try? await sync.enqueue("debug:echo", payload: payload, label: "Fixture Bakery \(n)")
            }
        }
    }

    /// `debug:echo` posts its payload to the fixture server's echo endpoint.
    private static func registerDebugEcho(_ registry: MutationRegistry) {
        registry.register("debug:echo", MutationHandler(
            execute: { payload, _ in try await ApiClient.shared.post("__fixture/echo", body: payload) },
            rollback: { payload in print("[sync] rolled back debug:echo \(JSONText.string(payload))") }
        ))
    }
    #endif
}
