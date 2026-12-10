import Foundation
import Observation
import ParchmentKit

/// `ask-preferences.store.ts` and `ask-settings.service.ts`: the account's Ask settings, changed here at once and on
/// the account, put back if the account refuses.
@Observable
final class AskPreferencesStore {
    static let shared = AskPreferencesStore()

    private(set) var preferences = AskPreferences()

    @ObservationIgnored private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    /// The account's copy, from `GET` or a push (11b).
    func adopt(_ json: JSONValue?) {
        preferences = AskPreferences(json: json)
    }

    func update(_ change: (inout AskPreferences) -> Void) async {
        let previous = preferences
        var next = preferences
        change(&next)
        guard next != previous else { return }
        preferences = next
        do {
            let saved: JSONValue = try await api.put("users/me/preferences", body: JSONValue.object(["ask": next.json, "origin": .string(PreferencesService.origin)]))
            adopt(saved["ask"] ?? next.json)
            if next.enabled != previous.enabled { await AskService.shared.loadAccess(fresh: true) }
        } catch {
            preferences = previous
            BannerStore.shared.error(String(localized: "settings.ask.saveFailed"))
        }
    }
}
