package app.parchment.services.watch

import app.parchment.ParchmentApp
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchPaths
import app.parchment.lib.watch.WatchReply
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await

/** Wakes the phone app for a watch's command and sends the reply back to that watch; routes the watch's own replies. */
class WatchCommandService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val link = (application as ParchmentApp).container.watchLink
        if (event.path.startsWith(WatchPaths.REPLY)) return link.deliver(event.path, event.data)
        val (id, command) = WatchCodec.command(event.path, event.data) ?: return
        runBlocking {
            val reply = runCatching { withContext(Dispatchers.Main) { link.handle(event.sourceNodeId, command) } }.getOrElse { WatchReply(false, WatchError.failed) }
            val message = WatchCodec.reply(id, reply)
            runCatching { Wearable.getMessageClient(this@WatchCommandService).sendMessage(event.sourceNodeId, message.path, message.bytes).await() }
        }
    }
}
