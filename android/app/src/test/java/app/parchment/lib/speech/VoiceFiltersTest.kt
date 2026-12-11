package app.parchment.lib.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `voice-filters.test.ts`. */
class VoiceFiltersTest {
    @Test
    fun regionsComeFromTheLanguagesVoices() {
        assertEquals(listOf("US", "GB"), VoiceFilters.regions(listOf("en-US", "en-GB", "es-ES", "en-US", "en"), "en"))
        assertEquals("GB", VoiceFilters.region("en-gb"))
        assertNull(VoiceFilters.region("en"))
    }

    @Test
    fun gendersAreDistinctAndSorted() {
        assertEquals(listOf("female", "male"), VoiceFilters.genders(listOf("male", null, "female", "male")))
    }

    @Test
    fun filtersNarrowByRegionAndGender() {
        assertTrue(VoiceFilters.matches("en-GB", "female", null, null))
        assertTrue(VoiceFilters.matches("en-GB", "female", "GB", "female"))
        assertFalse(VoiceFilters.matches("en-US", "female", "GB", null))
        assertFalse(VoiceFilters.matches("en-GB", null, null, "male"))
    }
}
