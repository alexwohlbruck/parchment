package app.parchment.wear.services.guidance

import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.outdoors.RouteElevation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.VibrationEffect
import android.os.VibratorManager
import app.parchment.lib.watch.GuidanceOwner
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.navInputs
import app.parchment.lib.watch.planSegments
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.guidance.BatteryLevel
import app.parchment.wear.lib.guidance.TAKE_OVER_AFTER_MS
import app.parchment.wear.lib.guidance.defaultVoice
import app.parchment.wear.lib.guidance.takeOverDue
import app.parchment.wear.services.link.PhoneChannel
import app.parchment.wear.stores.WatchStore
import app.parchment.wear.stores.guidance.GuideTrip
import app.parchment.wear.stores.guidance.GuidanceSettings
import app.parchment.wear.stores.guidance.SavedTripStore
import app.parchment.wear.stores.guidance.WatchGuidanceSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * One owner at a time (31k *Hand-off*): starts guidance on this watch, takes it over when the phone is left behind,
 * and moves it to and from the phone over the Data Layer.
 */
class WatchGuide(
    private val context: Context,
    private val scope: CoroutineScope,
    val session: WatchGuidanceSession,
    val settings: GuidanceSettings,
    private val store: WatchStore,
    private val phone: PhoneChannel,
    private val speech: WatchSpeech,
    private val saved: SavedTripStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var batteryWatched = false
    private var handingToPhone = false
    private var keepSaved = false

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) setBattery(level * 100 / scale)
        }
    }

    fun start() {
        scope.launch { watchForTakeOver() }
        scope.launch { session.state.map { it != null }.distinctUntilChanged().collect(::sessionRunning) }
        scope.launch {
            session.state.map { it?.takeUnless { local -> local.state.arrived }?.let { local -> Triple(local.route.routeId, local.voice, (local.along / SAVE_EVERY_M).toInt()) } }
                .distinctUntilChanged().drop(1)
                .collect { running ->
                    if (running != null) session.saved()?.let(saved::save)
                    else if (!keepSaved) saved.clear()
                    keepSaved = false
                }
        }
        scope.launch {
            phone.phone.map { it != null }.distinctUntilChanged().collect { reachable -> if (reachable && session.isActive && !session.isRetrace) claim() }
        }
    }

    /** Start on the watch: with no phone in reach, or when *Guide on* says this watch for the mode. */
    fun guidesHere(mode: String, phoneInReach: Boolean): Boolean = !phoneInReach || settings.values.value.guidesOnWatch(mode)

    fun startHere(plan: RoutePlan, destinationName: String): Boolean {
        if (plan.guide.isEmpty()) return false
        begin(GuideTrip(plan.guide, destinationName, plan.planId, now(), plan.legSegments, profile = plan.profile), tookOver = false)
        return true
    }

    /**
     * Picks up a trip the system stopped mid-way, guided again from where the watch is now. [startService] is false
     * when the guidance service itself is the one restarting.
     */
    fun restore(startService: Boolean = true): Boolean {
        if (session.isActive) return true
        val trip = saved.read()?.takeIf { it.restorable(now()) } ?: return false.also { saved.clear() }
        session.start(trip.trip(), trip.voice)
        if (startService) WatchGuidanceService.start(context)
        return true
    }

    /** Stops guiding here but keeps the trip, to pick up when the app next opens. */
    fun pause() {
        keepSaved = true
        session.stop()
    }

    /** Backtrack's way back (31n): guided here only, with no phone and no server. */
    fun startRetrace(segment: NavSegmentInput, profile: RouteElevation?, destinationName: String) {
        begin(GuideTrip(listOf(segment), destinationName, null, now(), retrace = true, profile = profile), tookOver = false)
    }

    /** End here; a phone in reach hears it, so its banner goes too. */
    fun end() {
        session.end()
        scope.launch { phone.send(WatchCommand.Ownership(GuidanceOwner.none)) }
    }

    /** A command the phone sent this watch (31k *Messages*). */
    suspend fun handle(command: WatchCommand): WatchReply = when (command) {
        is WatchCommand.Handoff -> {
            val inputs = navInputs(command.route.geometry)
            if (inputs.isEmpty()) WatchReply(false)
            else {
                val trip = GuideTrip(
                    inputs, store.guidance.value?.state?.destinationName, command.planId, command.startedAt, planSegments(command.route.geometry),
                    startAlong = command.progress.distanceAlong,
                )
                begin(trip, tookOver = false, voice = command.voice)
                WatchReply(true)
            }
        }
        is WatchCommand.Ownership -> when (command.owner) {
            GuidanceOwner.phone -> WatchReply(handToPhone())
            GuidanceOwner.none -> WatchReply(true).also { session.stop() }
            GuidanceOwner.watch -> WatchReply(session.isActive)
        }
        else -> WatchReply(false)
    }

    private fun begin(trip: GuideTrip, tookOver: Boolean, voice: VoiceMode? = null) {
        session.start(trip, voice ?: settings.values.value.voice ?: defaultVoice(speech.headphones), tookOver)
        store.clearGuidance()
        WatchGuidanceService.start(context)
        if (phone.phone.value != null && !tookOver && !trip.retrace) scope.launch { claim() }
    }

    /** Tells a phone in reach that the watch guides; the phone keeps it if it has moved lately, and the watch mirrors again. */
    private suspend fun claim() {
        val reply = phone.send(WatchCommand.Ownership(GuidanceOwner.watch, session.progress())) ?: return
        if (!reply.ok) session.stop()
    }

    /** Sends the trip to the phone; once it accepts, the watch stops and mirrors. */
    private suspend fun handToPhone(): Boolean {
        if (handingToPhone) return false
        val handoff = session.handoff() ?: return false
        handingToPhone = true
        return try {
            val accepted = phone.send(handoff)?.ok == true
            if (accepted) session.stop()
            accepted
        } finally {
            handingToPhone = false
        }
    }

    private fun setBattery(percent: Int) {
        session.setBattery(percent)
        if (session.batteryLevel == BatteryLevel.Critical && phone.phone.value != null && !session.isRetrace) scope.launch { handToPhone() }
    }

    private fun sessionRunning(running: Boolean) {
        if (running && !batteryWatched) {
            context.registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            batteryWatched = true
        } else if (!running && batteryWatched) {
            context.unregisterReceiver(battery)
            batteryWatched = false
        }
    }

    /** The phone guides and goes out of reach: after 30 s the watch guides on the route it holds, with one tap. */
    private suspend fun watchForTakeOver() {
        var awaySince: Long? = null
        combine(store.guidance, phone.phone) { mirrored, node -> mirrored to (node != null) }.collectLatest { (mirrored, reachable) ->
            val guiding = mirrored?.state?.let { it.active && !it.arrived } == true
            awaySince = if (guiding && !reachable && !session.isActive) awaySince ?: now() else null
            val since = awaySince ?: return@collectLatest
            delay((since + TAKE_OVER_AFTER_MS - now()).coerceAtLeast(0))
            val state = store.guidance.value?.state ?: return@collectLatest
            val route = store.steps.value
            if (phone.phone.value != null || session.isActive || route == null) return@collectLatest
            if (!takeOverDue(since, now(), settings.values.value.continuesOnWatch(state.mode), route.geometry.isNotEmpty())) return@collectLatest
            val trip = GuideTrip(navInputs(route.geometry), state.destinationName, route.planId, now(), planSegments(route.geometry))
            begin(trip, tookOver = true)
            tapOnce()
        }
    }

    private fun tapOnce() {
        context.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(VibrationEffect.createOneShot(TOOK_OVER_TAP_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private companion object {
        const val TOOK_OVER_TAP_MS = 250L
        /** The saved trip's progress is brought up to date this often along the route. */
        const val SAVE_EVERY_M = 250.0
    }
}
