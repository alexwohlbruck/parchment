package app.parchment.lib.identity

import app.parchment.lib.friends.LocationData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The `device-record` vectors, byte for byte: the web, iOS and Android all seal the same envelope. */
class DeviceEncryptionTest {
    private val vectors = Json.parseToJsonElement(
        checkNotNull(javaClass.classLoader?.getResource("identity/vectors.json")).readText(),
    ).jsonObject.getValue("vectors").jsonArray.map { it.jsonObject }.filter { it.getValue("kind").jsonPrimitive.content == "device-record" }

    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun sealsTheWebsEnvelopes() {
        assertEquals(2, vectors.size)
        for (vector in vectors) {
            val input = vector.getValue("input").jsonObject
            val expected = vector.getValue("expected").jsonObject
            fun str(key: String) = input.getValue(key).jsonPrimitive.content
            val seed = str("seed").unhex()
            val random = input.getValue("random").jsonArray.map { it.jsonPrimitive.content.unhex() }.iterator()
            val value = input.getValue("value").jsonObject
            assertEquals(expected.getValue("key").jsonPrimitive.content, DeviceEncryption.key(seed).joinToString("") { "%02x".format(it) })
            val envelope = if (str("record") == "device-info") {
                DeviceEncryption.sealInfo(
                    DeviceEncryption.Info(value.getValue("name").jsonPrimitive.content, value.getValue("model").jsonPrimitive.content),
                    seed, str("userId"), str("deviceId"), { random.next() },
                )
            } else {
                DeviceEncryption.sealLocation(
                    checkNotNull(LocationData.parse(value.toString())), seed, str("userId"), str("deviceId"), str("nonce"), { random.next() },
                )
            }
            assertEquals(expected.getValue("envelope").jsonPrimitive.content, envelope)
        }
    }

    @Test
    fun aReportOpensOnlyAtItsOwnTime() {
        val seed = ByteArray(32) { it.toByte() }
        val fix = LocationData(40.0, -75.0, timestamp = 1.0)
        val sealed = DeviceEncryption.sealLocation(fix, seed, "u", "d", "2026-01-02T03:04:05.000Z")
        assertEquals(fix, DeviceEncryption.openLocation(sealed, seed, "u", "d", "2026-01-02T03:04:05.000Z"))
        assertThrows(Exception::class.java) { DeviceEncryption.openLocation(sealed, seed, "u", "d", "2026-01-02T03:04:06.000Z") }
    }
}
