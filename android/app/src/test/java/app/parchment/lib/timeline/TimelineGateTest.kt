package app.parchment.lib.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

/** A Timeline link opened on a cold start, before the integrations arrive. */
class TimelineGateTest {
    @Test fun waitsForTheIntegrationsBeforeSayingThereIsNoTracker() {
        assertEquals(TimelineGate.Waiting, TimelineGate.of(hasAccess = true, integrationsSettled = false, locationHistoryActive = false))
        assertEquals(TimelineGate.NoIntegration, TimelineGate.of(hasAccess = true, integrationsSettled = true, locationHistoryActive = false))
        assertEquals(TimelineGate.Open, TimelineGate.of(hasAccess = true, integrationsSettled = false, locationHistoryActive = true))
    }

    @Test fun locksWithoutTheSubscriptionWhateverTheIntegrations() {
        assertEquals(TimelineGate.Locked, TimelineGate.of(hasAccess = false, integrationsSettled = false, locationHistoryActive = true))
    }
}
