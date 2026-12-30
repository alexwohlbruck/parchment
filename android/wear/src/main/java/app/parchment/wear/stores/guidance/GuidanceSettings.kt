package app.parchment.wear.stores.guidance

import android.content.SharedPreferences
import androidx.core.content.edit
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.watch.VoiceMode
import app.parchment.wear.lib.guidance.WATCH_CAMERA_MODES
import app.parchment.wear.lib.guidance.watchGuidesByDefault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The watch's own guidance settings (31k): its voice, *Guide on* and *Continue on this watch*, each per mode where it differs. */
class GuidanceSettings(private val prefs: SharedPreferences) {
    data class Values(
        /** Null until chosen: the session picks from the headphones. */
        val voice: VoiceMode? = null,
        val guideOnWatch: Map<String, Boolean> = emptyMap(),
        val continueOnWatch: Map<String, Boolean> = emptyMap(),
        /** The guidance map's view: heading up, as Google Maps on the watch, until changed. */
        val camera: CameraMode = CameraMode.HeadingUp,
    ) {
        fun guidesOnWatch(mode: String) = guideOnWatch[canonicalMode(mode)] ?: watchGuidesByDefault(mode)
        fun continuesOnWatch(mode: String) = continueOnWatch[canonicalMode(mode)] ?: watchGuidesByDefault(mode)
    }

    private val _values = MutableStateFlow(read())
    val values: StateFlow<Values> = _values.asStateFlow()

    fun setVoice(voice: VoiceMode) = write { putString(VOICE, voice.name) }

    fun setGuideOnWatch(mode: String, watch: Boolean) = write { putBoolean(GUIDE_ON + canonicalMode(mode), watch) }

    fun setContinueOnWatch(mode: String, on: Boolean) = write { putBoolean(CONTINUE + canonicalMode(mode), on) }

    fun setCamera(mode: CameraMode) = write { putString(CAMERA, mode.id) }

    private fun write(change: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = change)
        _values.value = read()
    }

    private fun read() = Values(
        voice = prefs.getString(VOICE, null)?.let { runCatching { VoiceMode.valueOf(it) }.getOrNull() },
        guideOnWatch = MODES.filter { prefs.contains(GUIDE_ON + it) }.associateWith { prefs.getBoolean(GUIDE_ON + it, false) },
        continueOnWatch = MODES.filter { prefs.contains(CONTINUE + it) }.associateWith { prefs.getBoolean(CONTINUE + it, false) },
        camera = prefs.getString(CAMERA, null)?.let(CameraMode::of)?.takeIf { it in WATCH_CAMERA_MODES } ?: CameraMode.HeadingUp,
    )

    companion object {
        /** The modes the watch guides, in the planner's words. */
        val MODES = listOf("walking", "cycling", "transit", "driving")
        private const val VOICE = "voice"
        private const val GUIDE_ON = "guideOn."
        private const val CONTINUE = "continueOnWatch."
        private const val CAMERA = "camera"
    }
}
