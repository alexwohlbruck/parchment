package app.parchment.services.speech

import app.parchment.lib.speech.VoiceSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's speech-player.service.test.ts. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpeechPlayerTest {
    private val options = SpeechOptions(lang = "en-US", rate = 1.25)

    private class Output : SpeechOutput {
        val synthesized = mutableListOf<String>()
        val played = mutableListOf<ByteArray>()
        val device = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        var synthesize: suspend (String) -> ByteArray = { "audio".toByteArray() }
        var playAudio: suspend (ByteArray) -> Unit = {}
        var playDevice: suspend (String) -> Unit = {}
        var source: VoiceSource? = null
        val deviceVoices = mutableListOf<String?>()

        override suspend fun source(options: SpeechOptions): VoiceSource = source ?: VoiceSource.Cloud(options.voice)

        override suspend fun synthesize(text: String, options: SpeechOptions): ByteArray {
            synthesized += text
            return synthesize(text)
        }

        override suspend fun playAudio(audio: ByteArray) {
            try {
                playAudio.invoke(audio)
                played += audio
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled += "audio"
                throw e
            }
        }

        override suspend fun playDevice(text: String, options: SpeechOptions) {
            device += text
            deviceVoices += options.deviceVoice
            try {
                playDevice.invoke(text)
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled += text
                throw e
            }
        }
    }

    private fun TestScope.player(output: Output) = SpeechPlayer(backgroundScope, output) { testScheduler.currentTime }

    @Test
    fun `plays server audio in order`() = runTest {
        val output = Output()
        val player = player(output)
        player.speak("Turn right", options.copy(voice = "af_heart"))
        player.speak("Keep left", options)
        runCurrent()
        assertEquals(listOf("Turn right", "Keep left"), output.synthesized)
        assertEquals(2, output.played.size)
        assertTrue(output.device.isEmpty())
    }

    @Test
    fun `speaks a device voice without asking the server`() = runTest {
        val output = Output().apply { source = VoiceSource.Device("en-us-x-tpf-local") }
        player(output).speak("Turn right", options)
        runCurrent()
        assertTrue(output.synthesized.isEmpty())
        assertEquals(listOf("Turn right"), output.device)
        assertEquals(listOf<String?>("en-us-x-tpf-local"), output.deviceVoices)
    }

    @Test
    fun `falls back once on a deadline and ignores late synthesis`() = runTest {
        val output = Output()
        val late = CompletableDeferred<ByteArray>()
        output.synthesize = { late.await() }
        player(output).speak("Turn right", options.copy(urgent = true))
        advanceTimeBy(1_501)
        assertEquals(listOf("Turn right"), output.device)
        late.complete("late".toByteArray())
        runCurrent()
        assertTrue(output.played.isEmpty())
    }

    @Test
    fun `interrupts pending synthesis for an urgent prompt`() = runTest {
        val output = Output()
        var first = true
        output.synthesize = { if (first) { first = false; awaitCancellation() } else "audio".toByteArray() }
        val player = player(output)
        player.speak("In a mile", options)
        runCurrent()
        player.speak("Turn now", options.copy(urgent = true))
        runCurrent()
        assertEquals(listOf("In a mile", "Turn now"), output.synthesized)
        assertEquals(1, output.played.size)
        assertTrue(output.device.isEmpty())
    }

    @Test
    fun `stops playback and drops queued prompts`() = runTest {
        val output = Output()
        output.playAudio = { awaitCancellation() }
        val player = player(output)
        player.speak("First", options)
        player.speak("Second", options)
        runCurrent()
        player.stop()
        runCurrent()
        assertEquals(listOf("First"), output.synthesized)
        assertTrue(output.device.isEmpty())
    }

    @Test
    fun `drops a prompt that expires while queued`() = runTest {
        val output = Output()
        val done = CompletableDeferred<Unit>()
        var first = true
        output.playAudio = { if (first) { first = false; done.await() } }
        val player = player(output)
        player.speak("First", options)
        player.speak("Expired", options.copy(maxAgeMs = 100))
        runCurrent()
        advanceTimeBy(200)
        done.complete(Unit)
        runCurrent()
        assertEquals(listOf("First"), output.synthesized)
    }

    @Test
    fun `falls back when playback fails`() = runTest {
        val output = Output()
        output.playAudio = { throw IllegalStateException("Cannot play") }
        player(output).speak("Turn left", options)
        runCurrent()
        assertEquals(listOf("Turn left"), output.device)
    }

    @Test
    fun `abandons expired playback and moves on`() = runTest {
        val output = Output()
        var first = true
        output.playAudio = { if (first) { first = false; awaitCancellation() } }
        val player = player(output)
        player.speak("Old instruction", options.copy(maxAgeMs = 100))
        player.speak("Next instruction", options)
        runCurrent()
        advanceTimeBy(101)
        runCurrent()
        assertEquals(listOf("audio"), output.cancelled)
        assertEquals(listOf("Old instruction", "Next instruction"), output.synthesized)
        assertTrue(output.device.isEmpty())
    }

    @Test
    fun `interrupts stalled device speech for an urgent prompt`() = runTest {
        val output = Output()
        output.synthesize = { throw IllegalStateException("Offline") }
        var first = true
        output.playDevice = { if (first) { first = false; awaitCancellation() } }
        val player = player(output)
        player.speak("Continue straight", options)
        runCurrent()
        player.speak("Turn now", options.copy(urgent = true))
        runCurrent()
        assertEquals(listOf("Continue straight"), output.cancelled)
        assertEquals(listOf("Continue straight", "Turn now"), output.device)
    }

    @Test
    fun `allows brief network delays for a non-urgent prompt`() = runTest {
        val output = Output()
        output.synthesize = { delay(2_000); "audio".toByteArray() }
        val player = player(output)
        player.speak("First instruction", options)
        advanceTimeBy(2_001)
        assertEquals(1, output.played.size)
        player.speak("Later instruction", options)
        advanceTimeBy(2_001)
        assertEquals(2, output.played.size)
        assertTrue(output.device.isEmpty())
    }

    @Test
    fun `does not run past the prompt's deadline`() = runTest {
        val output = Output()
        output.synthesize = { awaitCancellation() }
        player(output).speak("Turn soon", options.copy(maxAgeMs = 500))
        advanceTimeBy(501)
        runCurrent()
        assertTrue(output.played.isEmpty())
        assertTrue(output.device.isEmpty())
    }
}
