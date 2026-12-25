package app.parchment.wear.stores.outdoors

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import app.parchment.lib.outdoors.BacktrackFix
import app.parchment.lib.outdoors.BacktrackPath
import app.parchment.lib.outdoors.backtrackSegment
import app.parchment.services.storage.SecureStore
import app.parchment.types.Coordinates
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import app.parchment.lib.guidance.NavSegmentInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * Backtrack (31n): records the path walked under a `location` foreground service and turns it into a route to guide
 * back along, on the watch alone with no network. The path never leaves the watch.
 */
class BacktrackStore(context: Context, private val secure: SecureStore?, private val now: () -> Long = System::currentTimeMillis) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private val json = Json { ignoreUnknownKeys = true }
    private val _path = MutableStateFlow(secure?.read(KEY)?.let { runCatching { json.decodeFromString(BacktrackPath.serializer(), it) }.getOrNull() })
    val path: StateFlow<BacktrackPath?> = _path.asStateFlow()
    private var callback: LocationCallback? = null

    val isRecording: Boolean get() = _path.value?.isRecording == true

    fun start() {
        save(BacktrackPath(startedAt = now()))
    }

    fun stop() {
        stopLocation()
        _path.value?.takeIf { it.isRecording }?.let { save(it.copy(stoppedAt = now())) }
    }

    /** The way back as guidance takes it, with its heights when the fixes had them; null when too short. */
    fun retrace(word: (String) -> String): Pair<NavSegmentInput, app.parchment.lib.outdoors.RouteElevation?>? {
        stop()
        val path = _path.value?.takeIf { it.canRetrace } ?: return null
        return backtrackSegment(path.retrace, word) to path.retraceProfile
    }

    fun expire() {
        if (_path.value?.isExpired(now()) == true) clear()
    }

    fun clear() {
        stopLocation()
        _path.value = null
        secure?.remove(KEY)
    }

    val line: List<Coordinates> get() = _path.value?.line.orEmpty()

    /** Fixes every 5 s and 10 m, called by the foreground service while recording. */
    @SuppressLint("MissingPermission")
    fun startLocation() {
        if (callback != null) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, BacktrackPath.INTERVAL_MS)
            .setMinUpdateIntervalMillis(BacktrackPath.INTERVAL_MS)
            .setMinUpdateDistanceMeters(BacktrackPath.MIN_DISTANCE.toFloat())
            .build()
        val next = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) = result.locations.forEach(::receive)
        }
        callback = next
        client.requestLocationUpdates(request, next, Looper.getMainLooper())
    }

    fun stopLocation() {
        callback?.let(client::removeLocationUpdates)
        callback = null
    }

    private fun receive(location: Location) {
        val fix = BacktrackFix(location.latitude, location.longitude, if (location.hasMslAltitude()) location.mslAltitudeMeters else null, location.time)
        val accuracy = if (location.hasAccuracy()) location.accuracy.toDouble() else BacktrackPath.MAX_ACCURACY
        _path.value?.record(fix, accuracy)?.let(::save)
    }

    private fun save(next: BacktrackPath) {
        _path.value = next
        secure?.write(KEY, json.encodeToString(BacktrackPath.serializer(), next))
    }

    private companion object {
        const val KEY = "backtrack"
    }
}
