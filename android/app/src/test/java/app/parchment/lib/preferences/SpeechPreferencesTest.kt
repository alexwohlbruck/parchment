package app.parchment.lib.preferences

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechPreferencesTest {
    @Test fun `fills missing keys with the defaults`() {
        assertEquals(SpeechPreferences(), SpeechPreferences.merge(null))
        assertEquals(SpeechPreferences(rate = 1.25), SpeechPreferences.merge(Json.parseToJsonElement("""{"rate":1.25}""")))
    }

    @Test fun `picks automatically where a locale has no voice or an empty one`() {
        val prefs = SpeechPreferences.merge(Json.parseToJsonElement("""{"voices":{"en-US":"ava","es-ES":""}}"""))
        assertEquals("ava", prefs.voice("en-US"))
        assertNull(prefs.voice("es-ES"))
        assertNull(prefs.voice("fr-FR"))
    }
}
