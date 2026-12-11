package app.parchment.wear.views.guidance

import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.stores.WatchStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** No state for this long while guiding: the phone is out of reach (31c *Stale*). */
const val PHONE_AWAY_MS = 90_000L

fun isPhoneAway(received: WatchStore.Received?, nowMs: Long): Boolean =
    received != null && received.state.active && !received.state.arrived && nowMs - received.atMs > PHONE_AWAY_MS

/** The guidance mirror's buttons: they send the same commands as the phone's own. */
class GuidanceViewModel(
    private val scope: CoroutineScope,
    private val send: suspend (WatchCommand) -> WatchReply?,
) {
    fun setMuted(muted: Boolean) {
        scope.launch { send(WatchCommand.SetMuted(muted)) }
    }

    /** Ends at once, as the lock-screen card does: no confirmation. */
    fun end() {
        scope.launch { send(WatchCommand.EndGuidance) }
    }
}
