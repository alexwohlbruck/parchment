import Foundation

/// `realtime-bootstrap.ts`: every owner whose store exists registers before the first connect.
enum RealtimeBootstrap {
    static func registerAll(events: RealtimeEvents = .shared) {
        #if DEBUG
        if LaunchOptions.realtimeThrowingHandler { registerThrowingOwner(events) }
        #endif
        IntegrationsRealtime.register(events: events)
        PreferencesRealtime.register(events: events)
        CollectionsRealtime.register(events: events)
        BookmarksRealtime.register(events: events)
        RevocationsStore.register(events: events)
        FriendsStore.register(events: events)
        FriendLocationsStore.register(events: events)
        LocationSharingStore.register(events: events)
        DevicesStore.register(events: events)
    }

    #if DEBUG
    private struct DebugHandlerError: Error {}

    /// Registered first, so the isolation check can see the owners after it still run.
    private static func registerThrowingOwner(_ events: RealtimeEvents) {
        let names = RealtimeEvent.catalogue + [RealtimeEvents.reconnected]
        events.register("debug-throwing", Dictionary(uniqueKeysWithValues: names.map { ($0, { _ in throw DebugHandlerError() }) }))
    }
    #endif
}
