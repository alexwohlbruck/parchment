package app.parchment.services.ask

import app.parchment.lib.api.ApiClient
import app.parchment.lib.ask.SseParser
import app.parchment.lib.ask.decodeAskAccess
import app.parchment.lib.ask.decodeAskEvent
import app.parchment.types.AskAccess
import app.parchment.types.AskEvent
import app.parchment.types.AskRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Where Ask's access and answers come from: the server, or a debug stand-in. */
interface AskBackend {
    suspend fun access(): AskAccess
    fun events(request: AskRequest): Flow<AskEvent>
}

private val requestJson = Json { explicitNulls = false }

/**
 * `GET /ask/access` and `POST /ask`'s Server-Sent Events. The model can think for a minute between events and a question
 * runs up to ten calls, so there is no total timeout, only [IDLE_TIMEOUT_MS] between reads.
 */
class AskStream(private val api: ApiClient) : AskBackend {
    override suspend fun access(): AskAccess = decodeAskAccess(api.json.parseToJsonElement(api.send("GET", "ask/access")).jsonObject)

    override fun events(request: AskRequest): Flow<AskEvent> = channelFlow {
        api.stream("ask", requestJson.encodeToString(AskRequest.serializer(), request), "text/event-stream", IDLE_TIMEOUT_MS) { input ->
            val parser = SseParser()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                parser.feed(buffer, read).mapNotNull(::decodeAskEvent).forEach { send(it) }
            }
            parser.feed(FRAME_END).mapNotNull(::decodeAskEvent).forEach { send(it) }
        }
    }

    private companion object {
        const val IDLE_TIMEOUT_MS = 120_000L
        const val BUFFER_BYTES = 8_192
        val FRAME_END = "\n\n".toByteArray()
    }
}

/** A refusal's JSON body: `{ message, reason?, limit?, resetsAt? }`. */
internal fun refusal(body: String?): JsonObject? = body?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
