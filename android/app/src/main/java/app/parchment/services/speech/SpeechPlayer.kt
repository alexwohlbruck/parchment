package app.parchment.services.speech

import app.parchment.lib.speech.VoiceSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

// The web's services/speech/speech-player.service.ts: a short queue of prompts in an on-device voice, or the server voice
// with the device voice after a miss.

data class SpeechOptions(
    val lang: String,
    /** The server voice picked; null leaves it to the device voice, or the server's default. */
    val voice: String? = null,
    val rate: Double = 1.0,
    val urgent: Boolean = false,
    val maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
    /** The device voice picked on this phone. */
    val deviceVoice: String? = null,
)

interface SpeechOutput {
    suspend fun source(options: SpeechOptions): VoiceSource = VoiceSource.Cloud(options.voice)
    suspend fun synthesize(text: String, options: SpeechOptions): ByteArray
    suspend fun playAudio(audio: ByteArray)
    suspend fun playDevice(text: String, options: SpeechOptions)
}

const val DEFAULT_MAX_AGE_MS = 8_000L
const val MAX_QUEUED = 3
const val URGENT_SYNTHESIS_MS = 1_500L
const val SYNTHESIS_MS = 3_000L

class SpeechPlayer(
    private val scope: CoroutineScope,
    private val output: SpeechOutput,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Prompt(val text: String, val options: SpeechOptions, val expires: Long)

    private val queue = ArrayDeque<Prompt>()
    private var draining: Job? = null
    private var active: Job? = null

    fun speak(text: String, options: SpeechOptions) {
        if (text.isBlank()) return
        if (options.urgent) stop()
        if (queue.size >= MAX_QUEUED) queue.removeFirst()
        queue.addLast(Prompt(text, options, now() + options.maxAgeMs))
        drain()
    }

    fun stop() {
        queue.clear()
        active?.cancel()
    }

    private fun drain() {
        if (draining?.isActive == true) return
        draining = scope.launch {
            while (queue.isNotEmpty()) {
                val prompt = queue.removeFirst()
                val left = prompt.expires - now()
                if (left <= 0) continue
                val job = launch { withTimeoutOrNull(left) { play(prompt) } }
                active = job
                job.join()
                if (active === job) active = null
            }
        }
    }

    private suspend fun play(prompt: Prompt) {
        val source = output.source(prompt.options)
        if (source is VoiceSource.Device) return output.playDevice(prompt.text, prompt.options.copy(deviceVoice = source.id))
        val budget = minOf(if (prompt.options.urgent) URGENT_SYNTHESIS_MS else SYNTHESIS_MS, prompt.expires - now())
        try {
            val audio = withTimeout(budget) { output.synthesize(prompt.text, prompt.options.copy(voice = (source as VoiceSource.Cloud).id)) }
            output.playAudio(audio)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (prompt.expires > now()) output.playDevice(prompt.text, prompt.options)
        }
    }
}
