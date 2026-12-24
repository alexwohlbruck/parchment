package app.parchment.services.guidance

import app.parchment.lib.i18n.appLocaleTag
import android.content.Context
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.parchment.lib.directions.toJson
import app.parchment.lib.directions.tripOptionFromJson
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.guidance.legSegments
import app.parchment.services.device.CompassService
import app.parchment.services.speech.SpeechOptions
import app.parchment.services.speech.SpeechService
import app.parchment.services.system.lastKnownLocation
import app.parchment.stores.AppStore
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.GuidanceDevice
import app.parchment.stores.guidance.GuidanceSnapshot
import app.parchment.types.Coordinates
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** The guidance store's hands on Android: location, sensors, speech, the foreground service and the snapshot file. */
class AndroidGuidanceDevice(
    private val context: Context,
    private val speech: SpeechService,
    private val reroutes: RerouteService,
    private val appStore: AppStore,
    private val compassService: CompassService,
    private val corridors: CorridorService,
) : GuidanceDevice {
    private val location = GuidanceLocationSource(context)
    private val motion = GuidanceMotionSource(context)
    private val snapshots = GuidanceSnapshots(context)
    private val wakeLock = RideWakeLock(context)

    /** Debug builds: replaces the device's fixes with a drive along the guided route. */
    var simulation: SimulatedLocation? = null

    override val isForeground: Boolean
        get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    override val metric: Boolean get() = appStore.unitSystem.value == UnitSystem.Metric

    override val locale: String
        get() = appLocaleTag(context.resources.configuration.locales[0])

    override fun startLocation(intervalMs: Long, onFix: (Fix) -> Unit, onAvailability: (Boolean) -> Unit) {
        simulation?.let { return it.start(intervalMs, onFix) }
        location.onFix = onFix
        location.onAvailability = onAvailability
        try {
            location.start(intervalMs)
        } catch (_: SecurityException) {
            onAvailability(false)
        }
    }

    override fun stopLocation() {
        simulation?.run {
            stop()
            reset()
        }
        location.stop()
    }

    override fun startMotion(background: Boolean, onSample: (MotionSample) -> Unit) {
        motion.onMotion = onSample
        motion.start(background)
    }

    override fun stopMotion() = motion.stop()

    override fun keepAwake(awake: Boolean) = wakeLock.hold(awake)

    override fun speak(text: String, options: SpeechOptions) = speech.speak(text, options)

    override fun stopSpeech() = speech.stop()

    override fun releaseSpeech() = speech.release()

    override fun haptic() {
        context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
    }

    override fun startBackground(): Boolean = GuidanceService.start(context)

    override fun stopBackground() = GuidanceService.stop(context)

    override val gpsOffWithScreen: Boolean
        get() = context.getSystemService(PowerManager::class.java)?.locationPowerSaveMode.let {
            it == PowerManager.LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF || it == PowerManager.LOCATION_MODE_ALL_DISABLED_WHEN_SCREEN_OFF
        }

    override fun compass() = compassService.reading.value

    override suspend fun reroute(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String, preferences: JsonObject?) =
        reroutes.reroute(position, heading, speed, destination, mode, preferences)

    override suspend fun corridor(geometry: List<Coordinates>) = corridors.corridor(geometry)

    override fun saveSnapshot(snapshot: GuidanceSnapshot?) = snapshots.write(snapshot)

    override fun lastKnownFix(): Fix? = lastKnownLocation(context)?.let {
        Fix(it.time / 1000.0, Coordinates(it.latitude, it.longitude), it.accuracy.toDouble(), it.speed.toDouble().takeIf { _ -> it.hasSpeed() }, it.bearing.toDouble().takeIf { _ -> it.hasBearing() })
    }

    fun readSnapshot(): GuidanceSnapshot? = snapshots.read()
}

/** The guidance snapshot on disk, deleted when guidance stops. */
class GuidanceSnapshots(context: Context) {
    private val file = File(context.filesDir, "guidance-snapshot.json")

    fun write(snapshot: GuidanceSnapshot?) {
        if (snapshot == null) file.delete() else runCatching { file.writeText(encodeGuidanceSnapshot(snapshot).toString()) }
    }

    fun read(): GuidanceSnapshot? = runCatching { decodeGuidanceSnapshot(Json.parseToJsonElement(file.readText()) as JsonObject) }.getOrNull()

    fun clear() {
        file.delete()
    }
}

/** The snapshot as JSON; the guided segments ride as a copy of the trip's so their reroutes keep every field. */
internal fun encodeGuidanceSnapshot(snapshot: GuidanceSnapshot): JsonObject = buildJsonObject {
    put("trip", snapshot.trip.toJson())
    put("route", snapshot.trip.copy(segments = snapshot.segments).toJson())
    put("legIndex", snapshot.legIndex)
    put("startedAt", snapshot.startedAt)
    snapshot.destinationLabel?.let { put("destination", it) }
}

internal fun decodeGuidanceSnapshot(json: JsonObject): GuidanceSnapshot? {
    val trip = tripOptionFromJson(json["trip"] as? JsonObject ?: return null) ?: return null
    val legIndex = json["legIndex"]?.jsonPrimitive?.intOrNull ?: return null
    val segments = (json["route"] as? JsonObject)?.let(::tripOptionFromJson)?.segments ?: legSegments(trip, legIndex)
    return GuidanceSnapshot(
        trip,
        legIndex,
        segments,
        json["startedAt"]?.jsonPrimitive?.longOrNull ?: return null,
        (json["destination"] as? JsonPrimitive)?.content,
    )
}
