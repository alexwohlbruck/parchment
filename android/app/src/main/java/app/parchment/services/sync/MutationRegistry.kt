package app.parchment.services.sync

import kotlinx.serialization.json.JsonElement

/** Resolves offline ids during a flush. */
interface MutationContext {
    /** The server id mapped to an offline id, or the id itself. */
    fun resolveId(id: String): String

    /** Records that an offline id now has a server id. */
    suspend fun mapId(tempId: String, serverId: String)
}

/**
 * A replayable write. [execute] sends it and applies the server's answer through idempotent store
 * methods; [rollback] undoes the optimistic change when it's cancelled or fails for good.
 */
interface MutationHandler {
    suspend fun execute(payload: JsonElement, ctx: MutationContext)
    fun rollback(payload: JsonElement) {}
}

/** Handlers by entry type. Every handler registers at app start, so an entry from an earlier launch finds its own. */
class MutationRegistry {
    private val handlers = mutableMapOf<String, MutationHandler>()

    fun register(type: String, handler: MutationHandler) {
        handlers[type] = handler
    }

    operator fun get(type: String): MutationHandler? = handlers[type]
}
