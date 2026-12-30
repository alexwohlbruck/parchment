package app.parchment.services.subscription

import app.parchment.lib.api.ApiClient
import kotlinx.serialization.Serializable

/** What the apps need of `subscription.service.ts`: whether the server bills, and whether the user subscribes. */
class SubscriptionService(private val api: ApiClient) {
    @Serializable
    private data class Config(val billingEnabled: Boolean = false)

    @Serializable
    private data class Access(val subscription: Subscription? = null) {
        @Serializable
        data class Subscription(val hasSubscription: Boolean = false)
    }

    /** A subscriber on a server that bills; false on any failure. */
    suspend fun isSubscriber(): Boolean = runCatching {
        api.get<Config>("subscriptions/config").billingEnabled &&
            api.get<Access>("auth/sessions/current/permissions").subscription?.hasSubscription == true
    }.getOrDefault(false)
}
