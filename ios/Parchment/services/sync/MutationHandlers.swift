import Foundation
import ParchmentKit

/// Every queued write type, registered at launch (`mutation-handlers.ts`). Canvas creates register once the apps can
/// make them offline.
enum MutationHandlers {
    static func registerAll(registry: MutationRegistry = .shared) {
        registry.register("canvas:saveBody", MutationHandler(
            execute: { payload, context in try await CanvasesStore.shared.replaySaveBody(payload, resolveId: context.resolveId) },
            rollback: nil
        ))
        let bookmarks = BookmarksStore.shared
        registry.register("bookmark:create", MutationHandler(
            execute: { try await bookmarks.replayCreate($0, context: $1) },
            rollback: { bookmarks.rollbackCreate($0) }
        ))
        registry.register("bookmark:update", MutationHandler(
            execute: { try await bookmarks.replayUpdate($0, context: $1) },
            rollback: { bookmarks.rollbackRestore($0["previous"]) }
        ))
        registry.register("bookmark:remove", MutationHandler(
            execute: { try await bookmarks.replayRemove($0, context: $1) },
            rollback: { bookmarks.rollbackRestore($0["bookmark"]) }
        ))
        let canvases = CanvasesStore.shared
        registry.register("canvas:create", MutationHandler(
            execute: { try await canvases.replayCreate($0, context: $1) },
            rollback: { canvases.rollbackCreate($0) }
        ))
        registry.register("canvas:update", MutationHandler(
            execute: { try await canvases.replayRename($0, resolveId: $1.resolveId) },
            rollback: { canvases.rollbackRestore($0["previous"]) }
        ))
        registry.register("canvas:delete", MutationHandler(
            execute: { try await canvases.replayDelete($0, resolveId: $1.resolveId) },
            rollback: { canvases.rollbackRestore($0["previous"]) }
        ))
        let routes = RoutesStore.shared
        registry.register("route:create", MutationHandler(
            execute: { try await routes.replayCreate($0, context: $1) },
            rollback: { routes.rollbackCreate($0) }
        ))
        registry.register("route:update", MutationHandler(
            execute: { try await routes.replayUpdate($0, resolveId: $1.resolveId) },
            rollback: { routes.rollbackRestore($0["previous"]) }
        ))
        registry.register("route:delete", MutationHandler(
            execute: { try await routes.replayDelete($0, resolveId: $1.resolveId) },
            rollback: { routes.rollbackRestore($0["previous"]) }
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
