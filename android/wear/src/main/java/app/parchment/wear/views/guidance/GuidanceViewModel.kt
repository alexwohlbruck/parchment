package app.parchment.wear.views.guidance

import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.stores.WatchStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** No state for this long while guiding: the phone is out of reach (31c *Stale*). */
const val PHONE_AWAY_MS = 90_000L

fun isPhoneAway(received: WatchStore.Received?, nowMs: Long): Boolean =
    received != null && received.state.active && !received.state.arrived && nowMs - received.atMs > PHONE_AWAY_MS

/** The guidance screen's buttons: they act on the watch's own session while it guides, else send the phone's commands. */
class GuidanceViewModel(
    private val scope: CoroutineScope,
    private val send: suspend (WatchCommand) -> WatchReply?,
    private val local: LocalControls? = null,
) {
    interface LocalControls {
        val active: Boolean
        fun toggleMute()
        fun end()
        fun setVoice(voice: VoiceMode)
        fun settleHandoff() {}
    }

    fun setMuted(muted: Boolean) {
        if (local?.active == true) return local.toggleMute()
        scope.launch { send(WatchCommand.SetMuted(muted)) }
    }

    /** Ends at once, as the lock-screen card does: no confirmation. */
    fun end() {
        if (local?.active == true) return local.end()
        scope.launch { send(WatchCommand.EndGuidance) }
    }

    fun setVoice(voice: VoiceMode) {
        local?.setVoice(voice)
    }

    /** Go on a handoff card the watch's own session shows; the phone's card is answered on the phone. */
    fun settleHandoff() {
        if (local?.active == true) local.settleHandoff()
    }
}
