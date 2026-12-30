package app.parchment.wear.stores.guidance

import app.parchment.lib.directions.InstructionLanePlan
import app.parchment.lib.directions.Lane
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.watch.VoiceMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTripTest {
    private val drive = NavRouteFixtures.cityDrive().copy(lanePlan = listOf(InstructionLanePlan(1, listOf(Lane(listOf("right"), true, true)))))
    private val saved = SavedTrip(listOf(drive), "Work", "plan-1", startedAt = 5, voice = VoiceMode.all, savedAt = 1_000, along = 420.0)

    @Test
    fun theSavedLegRebuildsTheSameRoute() {
        val back = Json.decodeFromString(SavedTrip.serializer(), Json.encodeToString(SavedTrip.serializer(), saved))
        assertEquals(saved, back)
        val original = buildNavRoute(listOf(drive))
        val rebuilt = buildNavRoute(back.trip().inputs)
        assertEquals(original.steps.map { it.kind to it.startDistance }, rebuilt.steps.map { it.kind to it.startDistance })
        assertEquals(original.edges.size, rebuilt.edges.size)
        assertEquals(420.0, back.trip().startAlong)
    }

    @Test
    fun onlyARecentTripIsPickedUp() {
        assertTrue(saved.restorable(1_000 + SavedTrip.RESTORE_WITHIN_MS))
        assertFalse(saved.restorable(1_001 + SavedTrip.RESTORE_WITHIN_MS))
        assertFalse(saved.copy(inputs = emptyList()).restorable(1_000))
    }
}
