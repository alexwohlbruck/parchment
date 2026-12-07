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
    fun `nothing undecided after the first start skips the flow`() {
        assertEquals(emptyList<GuidancePermissionStep>(), guidancePermissionSteps(LocationGrant.Precise, true, true, explainerSeen = true))
        assertEquals(emptyList<GuidancePermissionStep>(), guidancePermissionSteps(LocationGrant.Precise, true, null, explainerSeen = true))
    }

    @Test
    fun `the first start explains even with everything granted`() {
        assertEquals(listOf(Explainer), guidancePermissionSteps(LocationGrant.Precise, true, null, explainerSeen = false))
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
    fun `a later start asks only for what is still undecided`() {
        assertEquals(listOf(Notifications), guidancePermissionSteps(LocationGrant.Precise, true, false, explainerSeen = true))
    }

    @Test
    fun `only precise location starts guidance`() {
        assertEquals(GuidancePermissionOutcome.Start, guidancePermissionOutcome(LocationGrant.Precise))
        assertEquals(GuidancePermissionOutcome.Approximate, guidancePermissionOutcome(LocationGrant.Approximate))
    }

    @Test
    fun `the grant reads precise over approximate, and refusal only once asked`() {
        assertEquals(LocationGrant.Precise, locationGrant(fine = true, coarse = true, asked = true))
        assertEquals(LocationGrant.Approximate, locationGrant(fine = false, coarse = true, asked = false))
        assertEquals(LocationGrant.Undecided, locationGrant(fine = false, coarse = false, asked = false))
        assertEquals(LocationGrant.Denied, locationGrant(fine = false, coarse = false, asked = true))
    }

    @Test
    fun `a second refusal stops the prompt`() {
        assertEquals(true, canAskLocation(asked = false, rationale = false))
        assertEquals(true, canAskLocation(asked = true, rationale = true))
        assertEquals(false, canAskLocation(asked = true, rationale = false))
    }
}
