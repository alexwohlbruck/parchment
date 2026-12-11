package app.parchment.lib.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceSelectionTest {
    private val installed = listOf(
        DeviceVoice("en-us-x-sfg-local", "en-US", 300),
        DeviceVoice("en-gb-x-gba-local", "en-GB", 400),
        DeviceVoice("en-us-x-iol-local", "en-US", 400),
        DeviceVoice("en-us-x-tpf-local", "en-US", 500),
        DeviceVoice("en-us-x-tpf-network", "en-US", 500, networkRequired = true),
        DeviceVoice("en-us-x-new-local", "en-US", 500, notInstalled = true),
        DeviceVoice("es-es-x-eea-local", "es-ES", 300),
    )

    @Test
    fun `automatic prefers very high quality then the exact region`() {
        assertEquals("en-us-x-tpf-local", automaticVoice(installed, "en-US")?.id)
        val withoutVeryHigh = installed.filter { it.quality < 500 }
        assertEquals("en-us-x-iol-local", automaticVoice(withoutVeryHigh, "en-US")?.id)
        assertEquals("en-gb-x-gba-local", automaticVoice(withoutVeryHigh, "en_GB")?.id)
    }

    @Test
    fun `network and not yet downloaded voices are never chosen`() {
        val ranked = rankedVoices(installed, "en-US").map { it.id }
        assertEquals(listOf("en-us-x-tpf-local", "en-us-x-iol-local", "en-gb-x-gba-local", "en-us-x-sfg-local"), ranked)
    }

    @Test
    fun `only basic device voices fall back to the server voice`() {
        assertNull(automaticVoice(installed, "es-ES"))
        assertEquals(VoiceSource.Cloud(null), voiceSource(installed, "es-ES", null, null))
        assertEquals(VoiceSource.Device("en-us-x-tpf-local"), voiceSource(installed, "en-US", null, null))
    }

    @Test
    fun `a picked voice wins while it is installed`() {
        assertEquals(VoiceSource.Device("en-us-x-sfg-local"), voiceSource(installed, "en-US", "en-us-x-sfg-local", null))
        assertEquals(VoiceSource.Device("en-us-x-tpf-local"), voiceSource(installed, "en-US", "gone", null))
        assertEquals(VoiceSource.Cloud("af_heart"), voiceSource(installed, "en-US", null, "af_heart"))
    }

    @Test
    fun `the engine's own default breaks a tie in quality`() {
        val voices = listOf(DeviceVoice("en-us-x-iob-local", "en-US", 400), DeviceVoice("en-us-x-tpf-local", "en-US", 400, engineDefault = true))
        assertEquals("en-us-x-tpf-local", automaticVoice(voices, "en-US")?.id)
    }

    @Test
    fun `groups list the most natural first`() {
        assertEquals(listOf(VoiceQuality.MOST_NATURAL, VoiceQuality.NATURAL, VoiceQuality.BASIC), voiceGroups(installed, "en-US").map { it.first })
        assertEquals(listOf(VoiceQuality.BASIC), voiceGroups(installed, "es").map { it.first })
    }

    @Test
    fun `switches to google's engine only when the default has nothing natural`() {
        val engines = listOf("com.samsung.SMT", GOOGLE_TTS)
        assertEquals(GOOGLE_TTS, preferredEngine("com.samsung.SMT", engines, defaultHasNatural = false))
        assertEquals("com.samsung.SMT", preferredEngine("com.samsung.SMT", engines, defaultHasNatural = true))
        assertEquals("com.samsung.SMT", preferredEngine("com.samsung.SMT", listOf("com.samsung.SMT"), defaultHasNatural = false))
    }
}
