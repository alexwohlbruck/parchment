package app.parchment.services.guidance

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
import app.parchment.services.speech.SpeechOptions
import app.parchment.services.speech.SpeechService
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
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** The guidance store's hands on Android: location, sensors, speech, the foreground service and the snapshot file. */
class AndroidGuidanceDevice(
    private val context: Context,
    private val speech: SpeechService,
    private val reroutes: RerouteService,
    private val appStore: AppStore,
) : GuidanceDevice {
    private val location = GuidanceLocationSource(context)
    private val motion = GuidanceMotionSource(context)
    private val snapshots = GuidanceSnapshots(context)

    /** Debug builds: replaces the device's fixes with a drive along the guided route. */
    var simulation: SimulatedLocation? = null

    override val isForeground: Boolean
        get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    override val metric: Boolean get() = appStore.unitSystem.value == UnitSystem.Metric

    override val locale: String
        get() = if (context.resources.configuration.locales[0].language == "es") "es-ES" else "en-US"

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

    override fun compassHeading(): Double? = null

    override suspend fun reroute(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String, preferences: JsonObject?) =
        reroutes.reroute(position, heading, speed, destination, mode, preferences)

    override fun saveSnapshot(snapshot: GuidanceSnapshot?) = snapshots.write(snapshot)

    fun readSnapshot(): GuidanceSnapshot? = snapshots.read()
}

/** The guidance snapshot on disk, deleted when guidance stops. */
class GuidanceSnapshots(context: Context) {
    private val file = File(context.filesDir, "guidance-snapshot.json")

    fun write(snapshot: GuidanceSnapshot?) {
        if (snapshot == null) {
            file.delete()
            return
        }
        val json = buildJsonObject {
            put("trip", snapshot.trip.toJson())
            put("legIndex", snapshot.legIndex)
            put("startedAt", snapshot.startedAt)
            snapshot.destinationLabel?.let { put("destination", it) }
        }
        runCatching { file.writeText(json.toString()) }
    }

    fun read(): GuidanceSnapshot? = runCatching {
        val json = Json.parseToJsonElement(file.readText()) as JsonObject
        val trip = tripOptionFromJson(json["trip"] as JsonObject) ?: return null
        GuidanceSnapshot(
            trip,
            json["legIndex"]!!.jsonPrimitive.content.toInt(),
            json["startedAt"]!!.jsonPrimitive.long,
            (json["destination"] as? JsonPrimitive)?.content,
        )
    }.getOrNull()

    fun clear() {
        file.delete()
    }
}
