package app.parchment.lib.subscription

import app.parchment.lib.i18n.MessageFormat
import app.parchment.lib.i18n.Translate
import org.junit.Assert.assertEquals
import org.junit.Test

class LockedFeatureTest {
    private val strings = mapOf(
        "subscription.availableOn" to "Available on Parchment {tier}",
        "settings.billing.plan.basic" to "Basic",
        "settings.billing.plan.premium" to "Premium",
    )
    private val t = Translate { key, args, count -> MessageFormat.format(strings.getValue(key), named = args, count = count) }

    @Test
    fun namesThePlanWithoutAnUpgradeLink() {
        assertEquals("Available on Parchment Basic", LockedFeature.note(LockedFeature.Tier.Basic, t))
        assertEquals("Available on Parchment Premium", LockedFeature.note(LockedFeature.Tier.Premium, t))
    }
}
