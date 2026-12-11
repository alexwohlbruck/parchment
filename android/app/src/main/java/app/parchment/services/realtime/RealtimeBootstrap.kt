package app.parchment.services.realtime

/** A store's realtime handlers, under the web's owner key. */
interface RealtimeOwner {
    val owner: String
    fun handlers(): Map<String, RealtimeHandler>
}

/** The web's realtime-bootstrap.ts: every owner whose store exists registers before the first connect. */
object RealtimeBootstrap {
    fun register(events: RealtimeEvents, owners: List<RealtimeOwner>) {
        owners.forEach { events.register(it.owner, it.handlers()) }
    }
}

/** `--realtime-throwing-handler`: an owner that throws, registered first, for the isolation check. */
object ThrowingRealtimeOwner : RealtimeOwner {
    override val owner = "debug-throwing"
    override fun handlers(): Map<String, RealtimeHandler> =
        listOf("integration:updated", "preferences:updated", RealtimeEvents.RECONNECTED)
            .associateWith { event -> { _ -> throw IllegalStateException("debug owner threw on $event") } }
}
