package app.parchment.lib.subscription

import app.parchment.lib.i18n.Translate

/**
 * Google Play's payments policy, like Apple's 3.1.1: the app never points anyone at a subscription bought outside the
 * store. A locked feature names the plan that has it and nothing more: no link, no price, no "Upgrade".
 */
object LockedFeature {
    enum class Tier(val nameKey: String) { Basic("settings.billing.plan.basic"), Premium("settings.billing.plan.premium") }

    fun note(tier: Tier, t: Translate): String = t("subscription.availableOn", mapOf("tier" to t(tier.nameKey)))
}
