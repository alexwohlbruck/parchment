package app.parchment.lib.identity

import app.parchment.lib.friends.LocationData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The web's lib/identity/device-encryption.ts: a device's name, model and latest report, sealed to the user's own devices. */
object DeviceEncryption {
    const val KEY_CONTEXT = "parchment-devices-v1"

    data class Info(val name: String, val model: String) {
        fun toJsonText(): String = JsJson.stringify(JsonObject(linkedMapOf("name" to JsonPrimitive(name), "model" to JsonPrimitive(model))))
    }

    fun key(seed: ByteArray): ByteArray = hkdf(seed, KEY_CONTEXT)

    fun infoAad(userId: String, deviceId: String) = Aad(userId, "device-info", deviceId, KEY_CONTEXT)

    /** The report's nonce is bound in, so a captured report can't be replayed as a later one. */
    fun locationAad(userId: String, deviceId: String, nonce: String) = Aad(userId, "device-location", deviceId, "$KEY_CONTEXT|ts=$nonce")

    fun sealInfo(info: Info, seed: ByteArray, userId: String, deviceId: String, random: RandomSource = RandomSource.Secure): String =
        CryptoEnvelope.sealString(info.toJsonText(), key(seed), infoAad(userId, deviceId), random)

    fun openInfo(envelope: String, seed: ByteArray, userId: String, deviceId: String): Info {
        val json = Json.parseToJsonElement(CryptoEnvelope.openString(envelope, key(seed), infoAad(userId, deviceId))).jsonObject
        return Info(json.getValue("name").jsonPrimitive.content, json.getValue("model").jsonPrimitive.content)
    }

    fun sealLocation(
        location: LocationData, seed: ByteArray, userId: String, deviceId: String, nonce: String, random: RandomSource = RandomSource.Secure,
    ): String = CryptoEnvelope.sealString(location.toJsonText(), key(seed), locationAad(userId, deviceId, nonce), random)

    fun openLocation(envelope: String, seed: ByteArray, userId: String, deviceId: String, nonce: String): LocationData? =
        LocationData.parse(CryptoEnvelope.openString(envelope, key(seed), locationAad(userId, deviceId, nonce)))
}
