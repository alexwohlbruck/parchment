package app.parchment.lib.ask

import app.parchment.types.AskCitation
import app.parchment.types.AskEvent
import app.parchment.types.AskSaved
import app.parchment.types.AskSource
import app.parchment.types.AskStep
import app.parchment.types.AskTrip
import app.parchment.types.IsochroneGeometry
import app.parchment.types.Place
import app.parchment.types.QueryIntent
import java.io.ByteArrayOutputStream
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Port of `createSseParser`: cuts a Server-Sent Events byte stream into its frames' data payloads. Bytes are buffered,
 * so a frame or a multi-byte character split across reads carries over.
 */
class SseParser {
    private val buffer = ByteArrayOutputStream()

    /** The payloads of every frame now whole. */
    fun feed(bytes: ByteArray, length: Int = bytes.size): List<String> {
        buffer.write(bytes, 0, length)
        val all = buffer.toByteArray()
        val payloads = mutableListOf<String>()
        var start = 0
        while (true) {
            val (end, next) = boundary(all, start) ?: break
            payload(all.decodeToString(start, end))?.let(payloads::add)
            start = next
        }
        buffer.reset()
        buffer.write(all, start, all.size - start)
        return payloads
    }

    /** The first blank line from [from]: `\n\n`, or `\n\r\n`. */
    private fun boundary(bytes: ByteArray, from: Int): Pair<Int, Int>? {
        for (i in from until bytes.size - 1) {
            if (bytes[i] != LF) continue
            if (bytes[i + 1] == LF) return i to i + 2
            if (i + 2 < bytes.size && bytes[i + 1] == CR && bytes[i + 2] == LF) return i to i + 3
        }
        return null
    }

    private fun payload(frame: String): String? = frame.split('\n')
        .map { it.removeSuffix("\r") }
        .filter { it.startsWith("data:") }
        .map { it.removePrefix("data:").removePrefix(" ") }
        .joinToString("\n")
        .ifEmpty { null }

    private companion object {
        const val LF = '\n'.code.toByte()
        const val CR = '\r'.code.toByte()
    }
}

private val eventJson = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

/** One frame's JSON as an event; null for an unknown type or JSON that won't decode, which the question skips. */
fun decodeAskEvent(data: String): AskEvent? = try {
    decodeAskEvent(eventJson.parseToJsonElement(data).jsonObject)
} catch (_: IllegalArgumentException) {
    null
}

private fun decodeAskEvent(o: JsonObject): AskEvent? {
    fun <T> field(name: String, serializer: KSerializer<T>): T? =
        o[name]?.takeIf { it !is JsonNull }?.let { eventJson.decodeFromJsonElement(serializer, it) }
    fun string(name: String) = (o[name] as? JsonPrimitive)?.contentOrNull
    return when (string("type")) {
        "step" -> AskEvent.Step(eventJson.decodeFromJsonElement(AskStep.serializer(), o))
        "draft" -> AskEvent.Draft(string("id") ?: return null, field("place", Place.serializer()))
        "reach" -> AskEvent.Reach(field("geometry", IsochroneGeometry.serializer()) ?: return null)
        "answer" -> AskEvent.Answer(
            text = string("text").orEmpty(),
            places = field("places", ListSerializer(AskCitation.serializer())).orEmpty(),
            browse = runCatching { field("browse", QueryIntent.serializer()) }.getOrNull(),
            followUps = field("followUps", ListSerializer(String.serializer())),
            sources = field("sources", ListSerializer(AskSource.serializer())),
        )
        "trip" -> AskEvent.Trip(eventJson.decodeFromJsonElement(AskTrip.serializer(), o))
        "route" -> AskEvent.Route(AskSaved(string("id") ?: return null, string("name").orEmpty()))
        "canvas" -> AskEvent.Canvas(AskSaved(string("id") ?: return null, string("name").orEmpty()))
        "archived" -> AskEvent.Archived(
            string("kind") ?: return null,
            string("id") ?: return null,
            o["archived"]?.jsonPrimitive?.booleanOrNull ?: return null,
        )
        "error" -> AskEvent.Error(string("message").orEmpty())
        "done" -> AskEvent.Done
        else -> null
    }
}
