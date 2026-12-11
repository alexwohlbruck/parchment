package app.parchment.services.locationhistory

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.parchment.ParchmentApp
import app.parchment.lib.locationhistory.RecordingActivity
import java.time.Instant

/**
 * Debug builds only: fakes an activity transition, which the emulator can't produce.
 * `adb shell am broadcast -a app.parchment.recording.DEBUG_TRANSITION --es activity walking -p app.parchment.debug`
 */
class DebugTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val activity = RecordingActivity.entries.firstOrNull { it.id == intent.getStringExtra("activity") } ?: return
        (context.applicationContext as ParchmentApp).container.locationRecorder.onTransition(activity, Instant.now())
    }
}
