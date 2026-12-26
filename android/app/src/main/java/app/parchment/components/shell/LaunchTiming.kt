package app.parchment.components.shell

import android.app.ActivityManager
import android.app.ApplicationStartInfo
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import androidx.core.content.edit
import app.parchment.BuildConfig
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * The milestones of a start in milliseconds since the process began: in the log, as trace sections, and the last ten
 * starts on the Developer page. Debug and profile builds only. A line names no place and no account.
 */
object LaunchTiming {
    /** Saved this long after the process began, however far the start has come. */
    private const val SAVE_AFTER_MS = 20_000L
    private const val KEPT = 10
    private const val FILE = "launch-times"
    private const val STARTS = "starts"

    private val marks = LinkedHashMap<String, Long>()
    private var saved = false

    private fun sinceStart() = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()

    /** Call first in the app; the line is written once the start is over. */
    fun begin(context: Context) {
        if (!BuildConfig.LAUNCH_OPTIONS) return
        mark("app code")
        Handler(Looper.getMainLooper()).postDelayed({ save(context) }, SAVE_AFTER_MS)
    }

    /** Notes [milestone] the first time it comes, from any thread. */
    fun mark(milestone: String) {
        if (!BuildConfig.LAUNCH_OPTIONS) return
        val at = sinceStart()
        synchronized(marks) { if (marks.putIfAbsent(milestone, at) != null) return }
        Log.i("ParchmentLaunch", "$milestone +${at}ms")
        Trace.beginSection("Parchment start: $milestone".take(127))
        Trace.endSection()
    }

    private fun save(context: Context) {
        // A process that a widget or a push started has nothing to tell.
        if (saved || synchronized(marks) { "activity" !in marks }) return
        saved = true
        val line = launchLine(
            LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).toString(),
            listOf(BuildConfig.VERSION_NAME, BuildConfig.BUILD_TYPE, Build.MODEL, "Android ${Build.VERSION.RELEASE}"),
            beforeProcess(context),
            synchronized(marks) { marks.toList() },
        )
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs.edit { putString(STARTS, (starts(context) + line).takeLast(KEPT).joinToString("\n")) }
    }

    /** Oldest first, one line each. */
    fun starts(context: Context): List<String> =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(STARTS, null)?.lines().orEmpty()

    /** Milliseconds from the tap to the process, where the system tells them. */
    private fun beforeProcess(context: Context): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return null
        return runCatching {
            val times = context.getSystemService(ActivityManager::class.java).getHistoricalProcessStartReasons(1).first().startupTimestamps
            val tapped = times[ApplicationStartInfo.START_TIMESTAMP_LAUNCH] ?: return null
            val forked = times[ApplicationStartInfo.START_TIMESTAMP_FORK] ?: return null
            (forked - tapped) / 1_000_000
        }.getOrNull()
    }
}

internal fun launchLine(at: String, about: List<String>, beforeProcess: Long?, marks: List<Pair<String, Long>>): String =
    (listOf(at) + about + "tap to process ${beforeProcess?.let { "$it" } ?: "unknown"}" + marks.map { (name, ms) -> "$name $ms" }).joinToString(" | ")
