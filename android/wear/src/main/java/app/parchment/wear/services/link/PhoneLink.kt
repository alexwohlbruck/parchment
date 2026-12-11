package app.parchment.wear.services.link

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.wear.remote.interactions.RemoteActivityHelper
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchPaths
import app.parchment.lib.watch.WatchReply
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** The watch's end of the phone link: which phone is in reach, and commands sent to it with their replies. */
class PhoneLink(private val context: Context, private val scope: CoroutineScope) {
    private val capabilities = Wearable.getCapabilityClient(context)
    private val messages = Wearable.getMessageClient(context)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<WatchReply>>()

    private val _phone = MutableStateFlow<Node?>(null)
    /** A paired phone with Parchment that's reachable now, over Bluetooth or the network. */
    val phone: StateFlow<Node?> = _phone

    private val _localNodeId = MutableStateFlow<String?>(null)
    val localNodeId: StateFlow<String?> = _localNodeId

    private val listener = CapabilityClient.OnCapabilityChangedListener { info -> _phone.value = info.nodes.firstOrNull { it.isNearby } ?: info.nodes.firstOrNull() }

    fun start() {
        scope.launch {
            runCatching {
                _localNodeId.value = Wearable.getNodeClient(context).localNode.await().id
                capabilities.addListener(listener, WatchPaths.PHONE_CAPABILITY).await()
                refresh()
            }.onFailure { Log.i(TAG, "No phone link: ${it.message}") }
        }
    }

    suspend fun refresh() {
        runCatching {
            val nodes = capabilities.getCapability(WatchPaths.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
            _phone.value = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
        }
    }

    /** Sends [command] to the phone and waits for its reply; null when there's no phone or no answer in time. */
    suspend fun send(command: WatchCommand, timeoutMs: Long = REPLY_TIMEOUT_MS): WatchReply? {
        val node = phone.value ?: return null
        val id = UUID.randomUUID().toString()
        val reply = CompletableDeferred<WatchReply>()
        pending[id] = reply
        return try {
            val message = WatchCodec.command(id, command)
            messages.sendMessage(node.id, message.path, message.bytes).await()
            withTimeoutOrNull(timeoutMs) { reply.await() }
        } catch (e: Exception) {
            Log.i(TAG, "${command.name} not sent: ${e.message}")
            null
        } finally {
            pending.remove(id)
        }
    }

    /** A reply from the phone, routed here by [WatchDataService]. */
    fun deliver(path: String, bytes: ByteArray) {
        val (id, reply) = WatchCodec.reply(path, bytes) ?: return
        pending.remove(id)?.complete(reply)
    }

    /** Opens Parchment on the phone, for sign-in there; the phone's App Link takes `parchment://`. */
    fun openOnPhone() {
        scope.launch {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("parchment://")).addCategory(Intent.CATEGORY_BROWSABLE)
                RemoteActivityHelper(context, Executors.newSingleThreadExecutor()).startRemoteActivity(intent).await()
            }.onFailure { Log.i(TAG, "Couldn't open the phone: ${it.message}") }
        }
    }

    private companion object {
        const val TAG = "PhoneLink"
        const val REPLY_TIMEOUT_MS = 15_000L
    }
}
