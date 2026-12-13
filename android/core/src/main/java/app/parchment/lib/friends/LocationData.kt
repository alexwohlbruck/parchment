package app.parchment.lib.friends

import app.parchment.lib.identity.JsJson
import app.parchment.lib.watch.SharedArrival
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/friends/location-data.ts: the plaintext inside every friend share.

/** [speed] in m/s, [heading] in degrees from north, [battery] 0–1, [timestamp] epoch ms. */
data class LocationData(
    val lat: Double,
    val lng: Double,
    val accuracy: Double? = null,
    val altitude: Double? = null,
    val altitudeAccuracy: Double? = null,
    val heading: Double? = null,
    val speed: Double? = null,
    val timestamp: Double,
    val battery: Double? = null,
    val batteryCharging: Boolean? = null,
    /** Share arrival (31o): sent only to the friends the user chose for the trip. */
    val arrival: SharedArrival? = null,
) {
    val coordinates get() = Coordinates(lat, lng)

    /** The web's field order; unknown values are left out, never written as null. */
    fun toJsonText(): String {
        val fields = linkedMapOf<String, JsonElement>()
        fun put(key: String, value: Double?) = value?.let { fields[key] = JsonPrimitive(it) }
        put("lat", lat)
        put("lng", lng)
        put("accuracy", accuracy)
        put("altitude", altitude)
        put("altitudeAccuracy", altitudeAccuracy)
        put("heading", heading)
        put("speed", speed)
        put("timestamp", timestamp)
        put("battery", battery)
        batteryCharging?.let { fields["batteryCharging"] = JsonPrimitive(it) }
        arrival?.let {
            fields["arrival"] = JsonObject(
                mapOf("name" to JsonPrimitive(it.destination), "at" to JsonPrimitive(it.arrivesAt), "arrived" to JsonPrimitive(it.arrived)),
            )
        }
        return JsJson.stringify(JsonObject(fields))
    }

    companion object {
        private fun arrival(json: JsonObject?): SharedArrival? {
            json ?: return null
            val name = (json["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            val at = (json["at"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() } ?: return null
            return SharedArrival(name, at.toLong(), (json["arrived"] as? JsonPrimitive)?.booleanOrNull ?: false)
        }

        /** `isValidLocationData`: finite coordinates on the globe and a finite timestamp, or null. */
        fun parse(text: String): LocationData? {
            val json = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            fun number(key: String) = (json[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
            val lat = number("lat")?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: return null
            val lng = number("lng")?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: return null
            val timestamp = number("timestamp")?.takeIf { it.isFinite() } ?: return null
            return LocationData(
                lat, lng, number("accuracy"), number("altitude"), number("altitudeAccuracy"), number("heading"), number("speed"), timestamp,
                number("battery"), (json["batteryCharging"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull,
                arrival(json["arrival"] as? JsonObject),
            )
        }
    }
}
