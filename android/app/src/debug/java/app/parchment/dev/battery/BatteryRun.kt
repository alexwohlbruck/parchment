package app.parchment.dev.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.parchment.stores.guidance.GuidanceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * `battery-run.ts`: battery level through a navigation run, sampled every 15 s and on each battery change. Outlives the
 * Developer page, as a run does.
 */
object BatteryRun {
    private const val SAMPLE_MS = 15_000L

    data class State(val startedAt: Long? = null, val readings: List<BatteryReport.Reading> = emptyList())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private var receiver: BroadcastReceiver? = null
    private var context: Context? = null
    private var guidance: GuidanceStore? = null

    fun start(context: Context, guidance: GuidanceStore) {
        stop()
        val app = context.applicationContext
        this.context = app
        this.guidance = guidance
        _state.value = State(startedAt = System.currentTimeMillis())
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = sample()
        }.also { app.registerReceiver(it, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
        ticker = scope.launch {
            while (true) {
                delay(SAMPLE_MS)
                sample()
            }
        }
        sample()
    }

    fun stop() {
        val job = ticker ?: return
        job.cancel()
        ticker = null
        sample()
        receiver?.let { context?.unregisterReceiver(it) }
        receiver = null
        _state.value = _state.value.copy(startedAt = null)
    }

    fun report(): String? {
        val readings = _state.value.readings.takeIf { it.isNotEmpty() } ?: return null
        val saving = context?.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        return BatteryReport.report(readings, BatteryReport.Meta(if (saving) "system" else "off", "${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE}"))
    }

    private fun sample() {
        val startedAt = _state.value.startedAt ?: return
        val app = context ?: return
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val navigating = guidance?.state?.value?.isActive == true
        val t = System.currentTimeMillis() - startedAt
        val reading = BatteryReport.Reading(
            t = t,
            level = if (level >= 0 && scale > 0) level.toDouble() / scale else null,
            charging = if (status < 0) null else status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            hidden = !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
            navigating = navigating,
            fixIntervalMs = guidance?.fixIntervalMs,
        )
        _state.value = _state.value.copy(readings = _state.value.readings + reading)
        if (t >= BatteryReport.RUN_DURATION_MS) stop()
    }
}
