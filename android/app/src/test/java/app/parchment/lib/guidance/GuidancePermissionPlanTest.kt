package app.parchment.lib.guidance

import app.parchment.lib.guidance.GuidancePermissionStep.Explainer
import app.parchment.lib.guidance.GuidancePermissionStep.Location
import app.parchment.lib.guidance.GuidancePermissionStep.Notifications
import app.parchment.lib.guidance.GuidancePermissionStep.Precise
import org.junit.Assert.assertEquals
import org.junit.Test

class GuidancePermissionPlanTest {
    @Test
    fun `a fresh install explains, then asks for location and notifications`() {
        assertEquals(listOf(Explainer, Location, Notifications), guidancePermissionSteps(LocationGrant.Undecided, true, false, explainerSeen = false))
    }

    @Test
    fun `the explainer shows once`() {
        assertEquals(listOf(Location), guidancePermissionSteps(LocationGrant.Undecided, true, true, explainerSeen = true))
    }

    @Test
    fun `nothing undecided skips the flow`() {
        assertEquals(emptyList<GuidancePermissionStep>(), guidancePermissionSteps(LocationGrant.Precise, true, true, explainerSeen = false))
        assertEquals(emptyList<GuidancePermissionStep>(), guidancePermissionSteps(LocationGrant.Precise, true, null, explainerSeen = false))
    }

    @Test
    fun `an approximate grant asks again for precise`() {
        assertEquals(listOf(Precise), guidancePermissionSteps(LocationGrant.Approximate, true, true, explainerSeen = true))
    }

    @Test
    fun `a denial the system won't ask again goes straight to the outcome`() {
        assertEquals(emptyList<GuidancePermissionStep>(), guidancePermissionSteps(LocationGrant.Denied, false, true, explainerSeen = true))
        assertEquals(GuidancePermissionOutcome.Denied, guidancePermissionOutcome(LocationGrant.Denied))
    }

    @Test
    fun `notifications alone need no explainer`() {
        assertEquals(listOf(Notifications), guidancePermissionSteps(LocationGrant.Precise, true, false, explainerSeen = false))
    }

    @Test
    fun `only precise location starts guidance`() {
        assertEquals(GuidancePermissionOutcome.Start, guidancePermissionOutcome(LocationGrant.Precise))
        assertEquals(GuidancePermissionOutcome.Approximate, guidancePermissionOutcome(LocationGrant.Approximate))
    }
}
