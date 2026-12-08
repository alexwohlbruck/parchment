package app.parchment.lib.locationhistory

import app.parchment.lib.geo.haversineMeters
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// 18d's recorder rules as pure functions: which fixes to keep, when the user is staying somewhere, the Overland
// feature Dawarich receives, and what an upload's answer means.

enum class RecordingMode(val id: String) {
    /** Places and routes: stays, plus GPS while moving. */
    Routes("routes"),

    /** Places only: stays and coarse large moves. */
    Places("places");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Routes
    }
}

enum class RecordingActivity(val id: String) {
    Stationary("stationary"), Walking("walking"), Running("running"), Cycling("cycling"), Driving("driving"), Unknown("unknown"),
}

/** One location fix as the recorder sees it. */
data class RecordingFix(
    val time: Instant,
    val lat: Double,
    val lng: Double,
    val accuracy: Double,
    val altitude: Double? = null,
    val verticalAccuracy: Double? = null,
    val speed: Double? = null,
    val course: Double? = null,
)

private fun distance(a: RecordingFix, lat: Double, lng: Double) = haversineMeters(a.lat, a.lng, lat, lng)

object Thinning {
    /** Keeps a fix that is accurate and new, and has moved enough, turned, or waited a minute since the last kept one. */
    fun keep(fix: RecordingFix, last: RecordingFix?, activity: RecordingActivity, mode: RecordingMode): Boolean {
        if (fix.accuracy < 0 || fix.accuracy > if (mode == RecordingMode.Places) 200.0 else 50.0) return false
        last ?: return true
        if (!fix.time.isAfter(last.time)) return false
        val moved = distance(last, fix.lat, fix.lng)
        val elapsed = Duration.between(last.time, fix.time).toMillis() / 1000.0
        val (minDistance, minSeconds) = threshold(activity)
        if (moved >= minDistance && elapsed >= minSeconds) return true
        val a = fix.course
        val b = last.course
        if (a != null && b != null && turn(a, b) >= 30 && moved >= 5) return true
        return elapsed >= 60 && moved >= fix.accuracy
    }

    private fun threshold(activity: RecordingActivity): Pair<Double, Double> = when (activity) {
        RecordingActivity.Walking, RecordingActivity.Running -> 15.0 to 5.0
        RecordingActivity.Cycling -> 25.0 to 4.0
        else -> 50.0 to 3.0
    }

    private fun turn(a: Double, b: Double): Double {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }
}

/**
 * Stays from location alone, for when activity recognition isn't allowed: five minutes of fixes within 100 m of their
 * centre begin one, and a fix past 150 m ends it.
 */
class StayDetector {
    sealed interface Event {
        data class Arrived(val lat: Double, val lng: Double, val at: Instant) : Event
        data class Departed(val lat: Double, val lng: Double, val at: Instant) : Event
    }

    private class Stay(val lat: Double, val lng: Double, val since: Instant)

    private var stay: Stay? = null
    private val window = ArrayDeque<RecordingFix>()

    val isStaying get() = stay != null

    fun add(fix: RecordingFix): Event? {
        stay?.let { current ->
            if (haversineMeters(current.lat, current.lng, fix.lat, fix.lng) <= EXIT_RADIUS) return null
            stay = null
            window.clear()
            window.addLast(fix)
            return Event.Departed(current.lat, current.lng, fix.time)
        }
        window.addLast(fix)
        var center = centroid()
        while (window.size > 1 && window.any { haversineMeters(center.first, center.second, it.lat, it.lng) > RADIUS }) {
            window.removeFirst()
            center = centroid()
        }
        val first = window.first()
        if (Duration.between(first.time, fix.time) < DWELL) return null
        stay = Stay(center.first, center.second, first.time)
        return Event.Arrived(center.first, center.second, first.time)
    }

    private fun centroid() = window.sumOf { it.lat } / window.size to window.sumOf { it.lng } / window.size

    companion object {
        const val RADIUS = 100.0
        const val EXIT_RADIUS = 150.0
        val DWELL: Duration = Duration.ofMinutes(5)
    }
}

/** The battery as the feature reports it; [level] 0–1, null when unknown. */
data class RecordingBattery(val state: State, val level: Double?) {
    enum class State(val id: String) { Unknown("unknown"), Charging("charging"), Full("full"), Unplugged("unplugged") }
}

/** The Overland feature Dawarich keeps, field for field, with unknown values left out. */
object OverlandFeature {
    fun encode(fix: RecordingFix, motion: RecordingActivity?, battery: RecordingBattery?, deviceId: String): JsonObject = buildJsonObject {
        put("type", "Feature")
        put("geometry", buildJsonObject {
            put("type", "Point")
            put("coordinates", JsonArray(listOf(JsonPrimitive(rounded(fix.lng, 5)), JsonPrimitive(rounded(fix.lat, 5)))))
        })
        put("properties", buildJsonObject {
            put("timestamp", fix.time.truncatedTo(ChronoUnit.SECONDS).toString())
            put("horizontal_accuracy", rounded(fix.accuracy, 1))
            fix.altitude?.let { put("altitude", rounded(it, 1)) }
            fix.verticalAccuracy?.takeIf { it >= 0 }?.let { put("vertical_accuracy", rounded(it, 1)) }
            fix.speed?.takeIf { it >= 0 }?.let { put("speed", rounded(it, 2)) }
            fix.course?.takeIf { it >= 0 }?.let { put("course", rounded(it, 1)) }
            motion?.takeIf { it != RecordingActivity.Unknown }?.let { put("motion", JsonArray(listOf(JsonPrimitive(it.id)))) }
            battery?.let { b ->
                put("battery_state", b.state.id)
                b.level?.takeIf { it >= 0 }?.let { put("battery_level", rounded(it, 2)) }
            }
            put("device_id", deviceId)
        })
    }

    /** `parchment-android-` and the first 8 hex characters of the device id; never the device's name. */
    fun deviceId(id: String) = "parchment-android-" + id.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }.take(8)

    private fun rounded(value: Double, places: Int): Double {
        val scale = 10.0.pow(places)
        return (value * scale).roundToLong() / scale
    }
}

/** What Dawarich's answer to a batch means for the queue. */
object RecordingUpload {
    enum class Outcome {
        Saved,

        /** Network, timeout, 5xx or 429: stays queued. */
        Retry,

        /** 401: a bad key or the points limit. */
        Refused,

        /** 422: one point's timestamp is bad. */
        Split,
        Failed,
    }

    fun outcome(status: Int): Outcome = when {
        status in 200..299 -> Outcome.Saved
        status == 401 -> Outcome.Refused
        status == 422 -> Outcome.Split
        status == 429 || status >= 500 -> Outcome.Retry
        else -> Outcome.Failed
    }

    /** Whether the buffer should become a batch now: 100 points, or one 15 minutes old. */
    fun isDue(count: Int, oldest: Instant?, now: Instant): Boolean {
        if (count <= 0) return false
        if (count >= 100) return true
        oldest ?: return false
        return Duration.between(oldest, now) >= Duration.ofMinutes(15)
    }

    /** A 422 batch split in two, to be sent again; a single bad point is dropped. */
    fun <T> halves(points: List<T>): List<List<T>> = if (points.size <= 1) emptyList() else points.chunked((points.size + 1) / 2)

    const val BATCH_SIZE = 500
    const val RETENTION_DAYS = 14L
    const val RETENTION_POINTS = 100_000
}
