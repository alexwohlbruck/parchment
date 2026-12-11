package app.parchment.components.shell

import android.os.Process
import android.os.SystemClock
import android.util.Log
import app.parchment.BuildConfig

/** Logs launch milestones in milliseconds since the process started, for cold-start measurements. Debug builds only. */
object LaunchTiming {
    private val logged = mutableSetOf<String>()

    fun mark(milestone: String) {
        if (!BuildConfig.DEBUG || !logged.add(milestone)) return
        Log.i("ParchmentLaunch", "$milestone +${SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()}ms")
    }
}
