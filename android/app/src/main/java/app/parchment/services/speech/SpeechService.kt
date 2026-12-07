package app.parchment.services.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.parchment.lib.api.ApiClient
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The web's services/speech/speech.service.ts on Android: server audio through MediaPlayer, TextToSpeech as the fallback,
// each prompt inside a transient, ducking audio focus request for navigation guidance.

@Serializable
data class SpeechVoice(val id: String, val name: String, val language: String, val gender: String? = null)

@Serializable
data class SpeechCatalog(val model: String = "", val voices: List<SpeechVoice> = emptyList())

private const val DEVICE_UTTERANCE_MS = 20_000L
private const val CATALOG_TIMEOUT_MS = 3_000L

private val GUIDANCE_AUDIO: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()

class SpeechService(private val context: Context, private val api: ApiClient, scope: CoroutineScope) : SpeechOutput {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private val player = SpeechPlayer(scope, this)

    fun speak(text: String, options: SpeechOptions) = player.speak(text, options)

    fun stop() {
        player.stop()
        tts?.stop()
    }

    /** Stops speech and lets the device voice go; the next prompt starts it again. */
    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ttsReady = null
    }

    suspend fun catalog(): SpeechCatalog = api.get("/speech", timeoutMs = CATALOG_TIMEOUT_MS)

    override suspend fun synthesize(text: String, options: SpeechOptions): ByteArray {
        val body = buildJsonObject {
            put("text", text)
            put("language", options.lang)
            options.voice?.takeIf { it.isNotEmpty() }?.let { put("voice", it) }
            put("rate", options.rate)
        }
        val response = api.postForBytes("/speech", body.toString())
        if (response.contentType?.startsWith("audio/") != true) throw IllegalStateException("Invalid speech audio")
        return response.bytes
    }

    override suspend fun playAudio(audio: ByteArray) = withFocus {
        val file = withContext(Dispatchers.IO) { File.createTempFile("prompt", ".mp3", context.cacheDir).apply { writeBytes(audio) } }
        try {
            playFile(file)
        } finally {
            file.delete()
        }
    }

    private suspend fun playFile(file: File) = suspendCancellableCoroutine { continuation ->
        val media = MediaPlayer()
        continuation.invokeOnCancellation { runCatching { media.stop() }; media.release() }
        try {
            media.setAudioAttributes(GUIDANCE_AUDIO)
            media.setDataSource(file.absolutePath)
            media.setOnCompletionListener {
                it.release()
                if (continuation.isActive) continuation.resume(Unit)
            }
            media.setOnErrorListener { mp, what, _ ->
                mp.release()
                if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException("MediaPlayer error $what")))
                true
            }
            media.prepare()
            media.start()
        } catch (e: Exception) {
            media.release()
            if (continuation.isActive) continuation.resumeWith(Result.failure(e))
        }
    }

    override suspend fun playDevice(text: String, options: SpeechOptions) = withFocus {
        val engine = deviceVoice() ?: return@withFocus
        engine.language = Locale.forLanguageTag(options.lang)
        engine.setSpeechRate(options.rate.toFloat())
        withTimeoutOrNull(DEVICE_UTTERANCE_MS) { speakDevice(engine, text) } ?: engine.stop()
    }

    private suspend fun speakDevice(engine: TextToSpeech, text: String) = suspendCancellableCoroutine { continuation ->
        val id = UUID.randomUUID().toString()
        continuation.invokeOnCancellation { engine.stop() }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == id && continuation.isActive) continuation.resume(Unit)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == id && continuation.isActive) continuation.resume(Unit)
            }
        })
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
    }

    private suspend fun deviceVoice(): TextToSpeech? {
        val ready = ttsReady ?: CompletableDeferred<Boolean>().also { deferred ->
            ttsReady = deferred
            tts = TextToSpeech(context) { status -> deferred.complete(status == TextToSpeech.SUCCESS) }.apply { setAudioAttributes(GUIDANCE_AUDIO) }
        }
        return tts.takeIf { ready.await() }
    }

    /** A prompt that can't get focus, such as during a call, is skipped and ages out of the queue. */
    private suspend fun withFocus(block: suspend () -> Unit) {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(GUIDANCE_AUDIO).build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        try {
            block()
        } finally {
            audio.abandonAudioFocusRequest(request)
        }
    }
}
