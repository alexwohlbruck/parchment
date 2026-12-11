package app.parchment.services.speech

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.parchment.lib.api.ApiClient
import app.parchment.lib.speech.DeviceVoice
import app.parchment.lib.speech.VoiceSource
import app.parchment.lib.speech.automaticVoice
import app.parchment.lib.speech.preferredEngine
import app.parchment.lib.speech.rankedVoices
import app.parchment.lib.speech.voiceSource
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

// The web's services/speech/speech.service.ts on Android: TextToSpeech's best local voice, or server audio through
// MediaPlayer with TextToSpeech covering a miss, each prompt inside a transient, ducking audio focus request.

@Serializable
data class SpeechVoice(val id: String, val name: String, val language: String, val gender: String? = null)

@Serializable
data class SpeechCatalog(val model: String = "", val voices: List<SpeechVoice> = emptyList())

private const val DEVICE_UTTERANCE_MS = 20_000L
private const val CATALOG_TIMEOUT_MS = 3_000L
private const val LEGACY_LANGUAGE_VOICE = "legacySetLanguageVoice"

private val GUIDANCE_AUDIO: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()

class SpeechService(private val context: Context, private val api: ApiClient, scope: CoroutineScope) : SpeechOutput {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private var engineChecked = false
    private var enginePackage: String? = null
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
        engineChecked = false
    }

    /** The local, installed voices of the engine guidance speaks through, starting it for [lang] if needed. */
    suspend fun deviceVoices(lang: String): List<DeviceVoice> = deviceVoice(lang)?.let(::voicesOf).orEmpty()

    /** Opens the engine's voice download screen, or the system's text-to-speech settings when it has none. */
    fun installVoicesIntent(): Intent {
        val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(enginePackage)
        val target = if (install.resolveActivity(context.packageManager) != null) install else Intent("com.android.settings.TTS_SETTINGS")
        return target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override suspend fun source(options: SpeechOptions): VoiceSource =
        voiceSource(deviceVoices(options.lang), options.lang, options.deviceVoice, options.voice)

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
        val engine = deviceVoice(options.lang) ?: return@withFocus
        val voices = engine.voices.orEmpty()
        val id = options.deviceVoice?.takeIf { wanted -> voices.any { it.name == wanted } }
            ?: rankedVoices(voicesOf(engine), options.lang).firstOrNull()?.id
        val voice = voices.firstOrNull { it.name == id }
        if (voice != null) engine.voice = voice else engine.language = Locale.forLanguageTag(options.lang)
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

    /** The engine, switched once to Google's when the default has no natural local voice for [lang]. */
    private suspend fun deviceVoice(lang: String): TextToSpeech? {
        val current = start(null) ?: return null
        if (engineChecked) return current
        engineChecked = true
        val preferred = preferredEngine(current.defaultEngine, current.engines.map { it.name }, automaticVoice(voicesOf(current), lang) != null)
        if (preferred == current.defaultEngine) return current
        current.shutdown()
        tts = null
        ttsReady = null
        return start(preferred) ?: start(null)
    }

    private suspend fun start(engineName: String?): TextToSpeech? {
        val ready = ttsReady ?: CompletableDeferred<Boolean>().also { deferred ->
            ttsReady = deferred
            tts = TextToSpeech(context, { status -> deferred.complete(status == TextToSpeech.SUCCESS) }, engineName)
                .apply { setAudioAttributes(GUIDANCE_AUDIO) }
        }
        val started = tts.takeIf { ready.await() }
        enginePackage = started?.let { engineName ?: it.defaultEngine }
        return started
    }

    /** Leaves out the per-language aliases Google's engine lists beside its real voices. */
    private fun voicesOf(engine: TextToSpeech): List<DeviceVoice> {
        val default = engine.defaultVoice?.name
        return engine.voices.orEmpty().filter { it.features?.contains(LEGACY_LANGUAGE_VOICE) != true }.map {
            DeviceVoice(
                id = it.name,
                language = it.locale.toLanguageTag(),
                quality = it.quality,
                networkRequired = it.isNetworkConnectionRequired,
                notInstalled = it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true,
                engineDefault = it.name == default,
            )
        }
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
