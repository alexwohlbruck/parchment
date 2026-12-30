package app.parchment.wear.services.guidance

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

/** Spoken prompts as navigation guidance: other audio ducks while one plays, and headphones take it when connected. */
class WatchSpeech(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    val headphones: Boolean
        get() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONES }

    fun speak(text: String) {
        Log.d(TAG, "say $text")
        val engine = tts ?: create()
        if (!ready) {
            pending = text
            return
        }
        audio.requestAudioFocus(focus)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun stop() {
        tts?.stop()
        audio.abandonAudioFocusRequest(focus)
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
        pending = null
    }

    private fun create(): TextToSpeech = TextToSpeech(context) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return@TextToSpeech
        tts?.apply {
            language = Locale.getDefault()
            setAudioAttributes(attributes)
        }
        pending?.let { pending = null; speak(it) }
    }.also { engine ->
        tts = engine
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                audio.abandonAudioFocusRequest(focus)
            }
            override fun onError(utteranceId: String?) {
                audio.abandonAudioFocusRequest(focus)
            }
        })
    }

    private companion object {
        const val TAG = "WatchSpeech"
        val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}
