import Foundation
import ParchmentKit

/// What the apps need of `subscription.service.ts`: whether the server bills, and whether the user subscribes.
struct SubscriptionService {
    var api: ApiClient = .shared

    private struct Config: Decodable { let billingEnabled: Bool }
    private struct Access: Decodable {
        struct Subscription: Decodable { let hasSubscription: Bool }
        let subscription: Subscription?
    }

    /// A subscriber on a server that bills; false on any failure.
    func isSubscriber() async -> Bool {
        async let config: Config? = try? await api.get("subscriptions/config")
        async let access: Access? = try? await api.get("auth/sessions/current/permissions")
        let (billing, session) = await (config, access)
        return billing?.billingEnabled == true && session?.subscription?.hasSubscription == true
    }
}
