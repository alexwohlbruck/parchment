package app.parchment.wear.services.link

import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchPaths
import app.parchment.wear.container
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Receives what the phone sends, even with the app closed: the session, the context, guidance (tapping the wrist for
 * its cues), sign-out and command replies.
 */
class WatchDataService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        when {
            event.path == WatchPaths.SESSION -> WatchCodec.session(event.data)?.let(container.sessions::adopt)
            event.path == WatchPaths.SIGN_OUT -> container.auth.wipe()
            event.path.startsWith(WatchPaths.REPLY) -> container.phone.deliver(event.path, event.data)
            event.path.startsWith(WatchPaths.COMMAND) -> answer(event)
        }
    }

    /** The phone's hand-off and ownership commands (31k), answered on the reply path it waits on. */
    private fun answer(event: MessageEvent) {
        val (id, command) = WatchCodec.command(event.path, event.data) ?: return
        container.scope.launch {
            val reply = container.guide.handle(command)
            val message = WatchCodec.reply(id, reply)
            runCatching { Wearable.getMessageClient(this@WatchDataService).sendMessage(event.sourceNodeId, message.path, message.bytes).await() }
        }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        events.filter { it.type == DataEvent.TYPE_CHANGED }.forEach { event ->
            val item = event.dataItem
            val path = item.uri.path.orEmpty()
            if (path.startsWith(WatchPaths.IMAGES)) {
                val asset = DataMapItem.fromDataItem(item).dataMap.getAsset(WatchPaths.IMAGE_ASSET) ?: return@forEach
                val key = path.removePrefix(WatchPaths.IMAGES)
                container.scope.launch {
                    runCatching { Wearable.getDataClient(this@WatchDataService).getFdForAsset(asset).await().inputStream.use { it.readBytes() } }
                        .onSuccess { container.images.save(key, it) }
                }
                return@forEach
            }
            val bytes = item.data ?: return@forEach
            when (path) {
                WatchPaths.CONTEXT -> WatchCodec.context(bytes)?.let(container.store::setPhoneContext)
                WatchPaths.GUIDANCE -> WatchCodec.guidance(bytes)?.let { state ->
                    if (container.guide.session.isActive) return@let
                    container.store.setGuidance(state)
                    container.ongoing.guidance(state)
                    container.haptics.play(state, container.store.context.value?.settings?.haptics ?: true)
                }
                WatchPaths.ROUTE -> WatchCodec.steps(bytes)?.let(container.store::setSteps)
                WatchPaths.KEYS -> WatchCodec.keys(bytes)?.let { envelope -> container.scope.launch { container.keys.receive(envelope) } }
                WatchPaths.SESSION -> WatchCodec.session(bytes)?.let { session ->
                    container.sessions.adopt(session)
                    Wearable.getDataClient(this).deleteDataItems(item.uri)
                }
            }
        }
    }
}
