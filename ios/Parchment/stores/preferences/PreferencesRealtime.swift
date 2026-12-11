import Foundation

/// `preferences-realtime.ts`: another device's save is adopted as it lands, and a reopened socket fetches what it missed.
enum PreferencesRealtime {
    static let owner = "preferences"

    static func register(events: RealtimeEvents = .shared, preferences: PreferencesStore = .shared, auth: AuthStore = .shared) {
        events.register(owner, [
            "preferences:updated": { payload in
                guard auth.me != nil else { return }
                preferences.adoptPushed(payload)
            },
            RealtimeEvents.reconnected: { _ in
                Task {
                    guard auth.me != nil else { return }
                    await preferences.refresh()
                }
            },
        ])
    }
}
