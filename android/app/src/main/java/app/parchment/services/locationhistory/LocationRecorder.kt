package app.parchment.services.locationhistory

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import app.parchment.lib.locationhistory.BackgroundOutcome
import app.parchment.lib.locationhistory.OverlandFeature
import app.parchment.lib.locationhistory.RecordingActivity
import app.parchment.lib.locationhistory.RecordingBattery
import app.parchment.lib.locationhistory.RecordingFix
import app.parchment.lib.locationhistory.RecordingMode
import app.parchment.lib.locationhistory.StayDetector
import app.parchment.lib.locationhistory.Thinning
import app.parchment.lib.geo.haversineMeters
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.time.Instant
import kotlinx.serialization.json.JsonObject

/**
 * 18d's recorder on Android: activity transitions say when the user starts and stops moving, a 150 m geofence around the
 * stay catches a departure they miss, coarse batched fixes stand in for iOS's significant changes, and in Places and
 * routes the [BackgroundLocationService] records the route between stays. Nothing it handles is logged.
 */
class LocationRecorder(private val context: Context, private val deviceId: () -> String?) {
    data class Config(val mode: RecordingMode, val savingBattery: Boolean, val paused: Boolean) {
        val effectiveMode get() = if (savingBattery) RecordingMode.Places else mode
    }

    /** Kept points, as Overland features with the time they were recorded. */
    var onPoints: (List<Pair<Instant, JsonObject>>) -> Unit = {}

    /** A stay began, so the route before it should reach the tracker soon. */
    var onStay: () -> Unit = {}

    private val activityClient by lazy { ActivityRecognition.getClient(context) }
    private val geofences by lazy { LocationServices.getGeofencingClient(context) }
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }

    var config: Config? = null
        private set
    private var lastKept: RecordingFix? = null
    private var stay: Pair<Double, Double>? = null
    private var activity = RecordingActivity.Unknown
    private var stillSince: Instant? = null
    private var fallback = StayDetector()

    val isRouting get() = BackgroundLocationService.recording

    /** Starts, or applies a new mode, pause or battery state. Call at every start, boot and update included. */
    fun apply(next: Config?) {
        if (next == config) return
        unregister()
        config = next
        next ?: return
        if (!backgroundGranted()) return
        if (next.paused) return
        register(next)
    }

    /** What the receiver hands over: transitions, a geofence exit, or coarse fixes. */
    fun onTransition(entered: RecordingActivity, at: Instant) {
        activity = entered
        if (entered == RecordingActivity.Stationary) {
            stillSince = at
            if (!isRouting) settleHere(at)
        } else {
            departed(at)
        }
    }

    fun onGeofenceExit(at: Instant) = departed(at)

    fun onCoarse(locations: List<Location>) = locations.forEach { handle(it, routing = false) }

    /** Each high-accuracy fix while the route is being recorded. */
    fun onRouteFix(location: Location) = handle(location, routing = true)

    private fun handle(location: Location, routing: Boolean) {
        val config = config ?: return
        if (config.paused) return
        if (location.isMock && !app.parchment.BuildConfig.DEBUG) return
        val fix = fix(location)
        if (!motionGranted()) {
            when (val event = fallback.add(fix)) {
                is StayDetector.Event.Arrived -> return arrived(event.lat, event.lng, event.at)
                is StayDetector.Event.Departed -> departed(event.at)
                null -> Unit
            }
        }
        record(fix, activity)
        val current = stay
        if (!routing) {
            if (current != null && haversineMeters(current.first, current.second, fix.lat, fix.lng) > ROUTE_START_METRES) departed(fix.time)
            return
        }
        val slow = location.hasSpeed() && location.speed < STILL_SPEED
        if (slow || activity == RecordingActivity.Stationary) {
            val since = stillSince ?: fix.time
            stillSince = since
            if (java.time.Duration.between(since, fix.time) >= STILL_FOR) arrived(fix.lat, fix.lng, since)
        } else {
            stillSince = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun settleHere(at: Instant) {
        if (!locationGranted()) return
        fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).addOnSuccessListener { location ->
            location?.let { arrived(it.latitude, it.longitude, at) }
        }
    }

    private fun arrived(lat: Double, lng: Double, at: Instant) {
        stopRoute()
        stay = lat to lng
        stillSince = null
        record(RecordingFix(at, lat, lng, 0.0), RecordingActivity.Stationary, force = true)
        fence(lat, lng)
        onStay()
    }

    private fun departed(at: Instant) {
        val current = stay
        if (current != null) {
            stay = null
            record(RecordingFix(at, current.first, current.second, 0.0), RecordingActivity.Stationary, force = true)
            geofences.removeGeofences(listOf(FENCE_ID))
        }
        startRoute()
    }

    private fun record(fix: RecordingFix, motion: RecordingActivity, force: Boolean = false) {
        val config = config ?: return
        if (config.paused) return
        if (!force) {
            if (!Thinning.keep(fix, lastKept, motion, config.effectiveMode)) return
            lastKept = fix
        }
        onPoints(listOf(fix.time to OverlandFeature.encode(fix, motion, battery(), OverlandFeature.deviceId(deviceId().orEmpty()))))
    }

    private fun startRoute() {
        val config = config ?: return
        if (config.paused || config.effectiveMode != RecordingMode.Routes || isRouting) return
        stillSince = null
        BackgroundLocationService.startRecording(context, vehicle = activity == RecordingActivity.Driving)
    }

    private fun stopRoute() {
        if (isRouting) BackgroundLocationService.stopRecording(context)
    }

    @SuppressLint("MissingPermission")
    private fun register(config: Config) {
        if (motionGranted()) {
            val transitions = TRANSITIONS.flatMap { type ->
                listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map {
                    ActivityTransition.Builder().setActivityType(type).setActivityTransition(it).build()
                }
            }
            runCatching { activityClient.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), RecordingReceiver.intent(context, RecordingReceiver.ACTION_TRANSITION)) }
        }
        val coarse = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, COARSE_INTERVAL_MS)
            .setMinUpdateDistanceMeters(COARSE_DISTANCE_M)
            .setMaxUpdateDelayMillis(COARSE_INTERVAL_MS * 2)
            .build()
        runCatching { fused.requestLocationUpdates(coarse, RecordingReceiver.intent(context, RecordingReceiver.ACTION_COARSE)) }
        stay?.let { (lat, lng) -> fence(lat, lng) }
        if (config.effectiveMode != RecordingMode.Routes) stopRoute()
    }

    @SuppressLint("MissingPermission")
    private fun unregister() {
        stopRoute()
        runCatching { activityClient.removeActivityTransitionUpdates(RecordingReceiver.intent(context, RecordingReceiver.ACTION_TRANSITION)) }
        runCatching { fused.removeLocationUpdates(RecordingReceiver.intent(context, RecordingReceiver.ACTION_COARSE)) }
        runCatching { geofences.removeGeofences(listOf(FENCE_ID)) }
        lastKept = null
        fallback = StayDetector()
    }

    @SuppressLint("MissingPermission")
    private fun fence(lat: Double, lng: Double) {
        if (!backgroundGranted()) return
        val geofence = Geofence.Builder()
            .setRequestId(FENCE_ID)
            .setCircularRegion(lat, lng, FENCE_RADIUS_M)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()
        val request = GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(geofence).build()
        runCatching { geofences.addGeofences(request, RecordingReceiver.intent(context, RecordingReceiver.ACTION_GEOFENCE)) }
    }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun locationGranted() = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    fun backgroundGranted() = locationGranted() && granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    /** What recording still lacks, or null when it has everything it needs. */
    fun missingPermission(): BackgroundOutcome? = when {
        !locationGranted() -> BackgroundOutcome.Denied
        !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> BackgroundOutcome.NeedsAlways
        !granted(Manifest.permission.ACCESS_FINE_LOCATION) -> BackgroundOutcome.NeedsPrecise
        else -> null
    }

    private fun motionGranted() = granted(Manifest.permission.ACTIVITY_RECOGNITION)

    private fun battery(): RecordingBattery {
        val manager = context.getSystemService(BatteryManager::class.java)
        val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }?.let { it / 100.0 }
        val state = when (manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> RecordingBattery.State.Charging
            BatteryManager.BATTERY_STATUS_FULL -> RecordingBattery.State.Full
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> RecordingBattery.State.Unplugged
            else -> RecordingBattery.State.Unknown
        }
        return RecordingBattery(state, level)
    }

    companion object {
        private const val FENCE_ID = "recording-stay"
        private const val FENCE_RADIUS_M = 150f
        private const val COARSE_INTERVAL_MS = 15 * 60_000L
        private const val COARSE_DISTANCE_M = 500f
        private const val ROUTE_START_METRES = 200.0
        private const val STILL_SPEED = 0.5f
        private val STILL_FOR: java.time.Duration = java.time.Duration.ofMinutes(3)
        private val TRANSITIONS = listOf(DetectedActivity.STILL, DetectedActivity.WALKING, DetectedActivity.RUNNING, DetectedActivity.ON_BICYCLE, DetectedActivity.IN_VEHICLE)

        fun activityOf(type: Int) = when (type) {
            DetectedActivity.STILL -> RecordingActivity.Stationary
            DetectedActivity.WALKING, DetectedActivity.ON_FOOT -> RecordingActivity.Walking
            DetectedActivity.RUNNING -> RecordingActivity.Running
            DetectedActivity.ON_BICYCLE -> RecordingActivity.Cycling
            DetectedActivity.IN_VEHICLE -> RecordingActivity.Driving
            else -> RecordingActivity.Unknown
        }

        fun fix(location: Location) = RecordingFix(
            time = Instant.ofEpochMilli(location.time),
            lat = location.latitude,
            lng = location.longitude,
            accuracy = if (location.hasAccuracy()) location.accuracy.toDouble() else -1.0,
            altitude = location.altitude.takeIf { location.hasAltitude() },
            verticalAccuracy = location.verticalAccuracyMeters.toDouble().takeIf { location.hasVerticalAccuracy() },
            speed = location.speed.toDouble().takeIf { location.hasSpeed() },
            course = location.bearing.toDouble().takeIf { location.hasBearing() },
        )
    }
}
