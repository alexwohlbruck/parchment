package app.parchment.stores.preferences

import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The web's preferences-realtime.ts: adopt another client's save, skipping this launch's own echo. */
class PreferencesRealtime(
    private val origin: String,
    private val adopt: (JsonObject) -> Unit,
    private val refetch: () -> Unit,
) : RealtimeOwner {
    override val owner = "preferences"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(
        "preferences:updated" to { payload ->
            val pushed = payload as? JsonObject
            if (pushed != null && (pushed["origin"] as? JsonPrimitive)?.content != origin) adopt(JsonObject(pushed - "origin"))
        },
        RealtimeEvents.RECONNECTED to { _ -> refetch() },
    )
}
