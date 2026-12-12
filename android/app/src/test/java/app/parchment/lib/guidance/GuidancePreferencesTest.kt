package app.parchment.lib.guidance

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class GuidancePreferencesTest {
    private fun merge(json: String) = GuidancePreferences.merge(Json.parseToJsonElement(json))

    @Test fun `cycles all, alerts, silent and back`() {
        assertEquals(SoundMode.Alerts, SoundMode.All.next)
        assertEquals(SoundMode.Silent, SoundMode.Alerts.next)
        assertEquals(SoundMode.All, SoundMode.Silent.next)
    }

    @Test fun `fills keys added since the account last saved`() {
        val prefs = merge("""{"cameraMode":"north-up"}""")
        assertEquals(CameraMode.NorthUp, prefs.cameraMode)
        assertEquals(true, prefs.adaptiveSpeech)
        assertEquals(GuidancePreferences.DEFAULT_SOUND, prefs.sound)
    }

    @Test fun `ignores values it can't read and keeps keys it doesn't`() {
        val prefs = merge("""{"cameraMode":"sideways","adaptiveSpeech":"yes","vehicle":{"model":"bike"}}""")
        assertEquals(CameraMode.Follow3d, prefs.cameraMode)
        assertEquals(true, prefs.adaptiveSpeech)
        assertEquals(Json.parseToJsonElement("""{"model":"bike"}"""), prefs.toJson()["vehicle"])
        assertEquals(JsonPrimitive("north-up"), prefs.copy(cameraMode = CameraMode.NorthUp).toJson()["cameraMode"])
    }

    @Test fun `reads and writes sound under the canonical mode`() {
        val prefs = merge("""{"sound":{"biking":"silent","walking":"all"}}""")
        assertEquals(SoundMode.Silent, prefs.soundMode("biking"))
        assertEquals(SoundMode.Silent, prefs.soundMode("cycling"))
        assertEquals(SoundMode.All, prefs.soundMode("driving"))
        assertEquals(SoundMode.All, prefs.cycleSoundMode("biking").sound["cycling"])
    }

    @Test fun `prefers a cycling setting over a legacy biking one`() {
        assertEquals(SoundMode.Alerts, merge("""{"sound":{"cycling":"alerts","biking":"silent"}}""").soundMode("cycling"))
    }

    @Test fun `taps the wrist by default and keeps the choice`() {
        assertEquals(true, merge("{}").watchHaptics)
        val off = merge("{\"watchHaptics\":false}")
        assertEquals(false, off.watchHaptics)
        assertEquals(false, GuidancePreferences.merge(off.toJson()).watchHaptics)
    }
}
