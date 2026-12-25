package app.parchment.lib.guidance

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// A ride as the estimator saw it, one JSON object per line, so a real subway ride can be replayed in a test. iOS writes
// and reads the same format (RideTrace.swift).

sealed interface RideTraceEvent

data class RideMotion(val sample: MotionSample) : RideTraceEvent

/** One estimator tick: the observation, and the feed's latest calls for the run when it had them. */
data class RideTick(val observation: RideObservation, val calls: Map<String, Double>? = null, val known: Set<String> = emptySet()) : RideTraceEvent

data class RideTrace(
    val stops: List<RideStop>,
    val start: RideStart,
    val realtime: Boolean,
    /** In the order they happened. */
    val events: List<RideTraceEvent>,
)

/** Writes a ride's trace through [write], a line at a time, and calls [finish] once the ride is over. */
class RideTraceRecorder(private val write: (String) -> Unit, private val finish: () -> Unit = {}) {
    fun end() = finish()

    fun begin(stops: List<RideStop>, start: RideStart, realtime: Boolean) = write(
        buildJsonObject {
            put("type", "ride")
            put("realtime", realtime)
            put("start", buildJsonObject { put("s", start.s); put("t", start.t) })
            put("stops", buildJsonArray {
                stops.forEach { stop ->
                    add(buildJsonObject {
                        put("key", stop.key)
                        put("name", stop.name)
                        put("s", stop.s)
                        stop.timeMs?.let { put("time", it) }
                        stop.departureMs?.let { put("departure", it) }
                    })
                }
            })
        }.toString(),
    )

    fun motion(sample: MotionSample) = write(
        buildJsonObject {
            put("type", "motion")
            put("t", sample.t)
            put("a", vec(sample.accelWithGravity))
            put("r", vec(sample.rotationRate))
            sample.pressure?.let { put("p", it) }
        }.toString(),
    )

    fun tick(tick: RideTick) = write(
        buildJsonObject {
            val o = tick.observation
            put("type", "tick")
            put("now", o.now)
            o.still?.let { put("still", it) }
            o.fix?.let { put("fix", fix(it)) }
            o.vehicle?.let { put("vehicle", fix(it)) }
            o.vehicleStop?.let { report ->
                put("stop", buildJsonObject { put("t", report.t); put("stop", report.stop); put("status", report.status.name) })
            }
            tick.calls?.let { calls ->
                put("calls", JsonObject(calls.mapValues { JsonPrimitive(it.value) }))
                put("known", JsonArray(tick.known.map(::JsonPrimitive)))
            }
        }.toString(),
    )

    private fun vec(v: Vec3) = buildJsonArray { add(JsonPrimitive(v.x)); add(JsonPrimitive(v.y)); add(JsonPrimitive(v.z)) }

    private fun fix(f: RideFix) = buildJsonObject { put("t", f.t); put("s", f.s); put("accuracy", f.accuracy); put("offset", f.offset) }
}

private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement.vec(): Vec3? {
    val v = (this as? JsonArray)?.mapNotNull { it.jsonPrimitive.doubleOrNull }?.takeIf { it.size == 3 } ?: return null
    return Vec3(v[0], v[1], v[2])
}

private fun JsonElement?.rideFix(): RideFix? {
    val o = this as? JsonObject ?: return null
    return RideFix(o.num("t") ?: return null, o.num("s") ?: return null, o.num("accuracy") ?: return null, o.num("offset") ?: 0.0)
}

/** A trace [RideTraceRecorder] wrote, or null without its header. Lines it can't read are skipped. */
fun decodeRideTrace(lines: Sequence<String>): RideTrace? {
    var header: JsonObject? = null
    val events = mutableListOf<RideTraceEvent>()
    for (line in lines) {
        val o = runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull() ?: continue
        when (o.text("type")) {
            "ride" -> header = o
            "motion" -> {
                val t = o.num("t") ?: continue
                val a = o["a"]?.vec() ?: continue
                events += RideMotion(MotionSample(t, a, o["r"]?.vec() ?: Vec3(0.0, 0.0, 0.0), o.num("p")))
            }
            "tick" -> {
                val report = (o["stop"] as? JsonObject)?.let { r ->
                    val status = VehicleStopStatus.entries.find { it.name == r.text("status") }
                    if (status == null) null else RideVehicleStop(r.num("t") ?: return@let null, r.text("stop") ?: return@let null, status)
                }
                val still = (o["still"] as? JsonPrimitive)?.booleanOrNull
                val observation = RideObservation(o.num("now") ?: continue, o["fix"].rideFix(), still, o["vehicle"].rideFix(), report)
                val calls = (o["calls"] as? JsonObject)?.mapNotNull { (k, v) -> v.jsonPrimitive.doubleOrNull?.let { k to it } }?.toMap()
                val known = (o["known"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty()
                events += RideTick(observation, calls, known)
            }
        }
    }
    val h = header ?: return null
    val start = h["start"]?.jsonObject ?: return null
    val stops = h["stops"]?.jsonArray?.mapNotNull { e ->
        val s = e as? JsonObject ?: return@mapNotNull null
        RideStop(s.text("key") ?: return@mapNotNull null, s.text("name").orEmpty(), s.num("s") ?: return@mapNotNull null, s.num("time"), s.num("departure"))
    } ?: return null
    return RideTrace(stops, RideStart(start.num("s") ?: return null, start.num("t") ?: return null), (h["realtime"] as? JsonPrimitive)?.booleanOrNull == true, events)
}

/**
 * Runs [trace] back through the estimator as the app drives it: motion into the same stillness detector the guidance
 * engine uses, and the feed's calls applied before each tick. A trace without motion replays the stillness it recorded.
 */
fun replayRide(trace: RideTrace): List<RideEstimate> {
    val estimator = RideEstimator(trace.stops, trace.start, trace.realtime)
    val stillness = StillnessDetector()
    var sensed = false
    return trace.events.mapNotNull { event ->
        when (event) {
            is RideMotion -> {
                sensed = true
                stillness.push(event.sample)
                null
            }
            is RideTick -> {
                event.calls?.let { estimator.retime(it, event.known, event.observation.now) }
                estimator.update(if (sensed) event.observation.copy(still = stillness.isStill()) else event.observation)
            }
        }
    }
}
