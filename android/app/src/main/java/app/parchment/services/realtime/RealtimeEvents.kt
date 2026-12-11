package app.parchment.services.realtime

import kotlinx.serialization.json.JsonElement

typealias RealtimeHandler = (payload: JsonElement) -> Unit

/**
 * The web's realtime-events.ts: owner → event → handler. Handlers live beside the stores that own the
 * state and must be idempotent; they decode their payload leniently and ignore what doesn't fit.
 */
class RealtimeEvents(private val log: (String, Throwable) -> Unit = { _, _ -> }) {
    private val handlers = LinkedHashMap<String, Map<String, RealtimeHandler>>()

    /** Replaces [owner]'s whole map, keeping its place in the dispatch order; [first] puts a new owner ahead of the rest. */
    fun register(owner: String, handlers: Map<String, RealtimeHandler>, first: Boolean = false) {
        if (!first || owner in this.handlers) {
            this.handlers[owner] = handlers.toMap()
            return
        }
        val rest = LinkedHashMap(this.handlers)
        this.handlers.clear()
        this.handlers[owner] = handlers.toMap()
        this.handlers.putAll(rest)
    }

    fun unregister(owner: String) {
        handlers.remove(owner)
    }

    val owners: List<String> get() = handlers.keys.toList()

    /** Every owner's handler for [event], in registration order; one that throws is logged and the rest still run. */
    fun dispatch(event: String, payload: JsonElement) {
        for ((owner, byEvent) in handlers.entries.toList()) {
            val handler = byEvent[event] ?: continue
            try {
                handler(payload)
            } catch (e: Exception) {
                log("$owner's handler for $event threw", e)
            }
        }
    }

    companion object {
        const val RECONNECTED = "realtime:reconnected"
    }
}
