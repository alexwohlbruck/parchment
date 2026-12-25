package app.parchment.wear.services.guidance

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.wear.lib.guidance.CueGate
import app.parchment.wear.lib.guidance.hapticPattern

/** Taps the wrist for the phone's turn cues (31c, exception E5), whether or not the app is in front. */
class HapticPlayer(context: Context) {
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val gate = CueGate()

    fun play(state: WatchGuidanceState, hapticsOn: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val cue = gate.take(state, hapticsOn, nowMs) ?: return
        val pattern = hapticPattern(cue) ?: return
        Log.d(TAG, "cue ${cue.kind} ${cue.turn} ${cue.id}")
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    /** A cue from the watch's own session, already gated by it. */
    fun tap(cue: WatchCue) {
        val pattern = hapticPattern(cue) ?: return
        Log.d(TAG, "local cue ${cue.kind} ${cue.turn} ${cue.id}")
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private companion object {
        const val TAG = "WatchHaptics"
    }
}
