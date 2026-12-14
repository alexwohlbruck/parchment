package app.parchment.wear.services.link

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.wear.remote.interactions.RemoteActivityHelper
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchLinkKey
import com.google.android.gms.wearable.PutDataRequest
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
/** What guidance needs of the phone: whether one is in reach, and a command answered by it. */
interface PhoneChannel {
    /** A paired phone with Parchment that's reachable now. */
    val phone: StateFlow<Node?>

    /** Sends [command] to the phone and waits for its reply; null when there's no phone or no answer in time. */
    suspend fun send(command: WatchCommand): WatchReply?
}

class PhoneLink(private val context: Context, private val scope: CoroutineScope) : PhoneChannel {
    private val capabilities = Wearable.getCapabilityClient(context)
    private val messages = Wearable.getMessageClient(context)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<WatchReply>>()

    private val _phone = MutableStateFlow<Node?>(null)
    override val phone: StateFlow<Node?> = _phone

    private val _localNodeId = MutableStateFlow<String?>(null)
    val localNodeId: StateFlow<String?> = _localNodeId

    private val listener = CapabilityClient.OnCapabilityChangedListener { info ->
        _phone.value = info.nodes.firstOrNull { it.isNearby } ?: info.nodes.firstOrNull()
        scope.launch { checkPaired() }
    }

    /** Called when no paired phone has Parchment any longer, though one had: unpaired, or the app removed (31m wipe). */
    var onPhoneGone: suspend () -> Unit = {}
    private val prefs = context.getSharedPreferences("phone-link", Context.MODE_PRIVATE)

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
        checkPaired()
    }

    /** Paired phones with Parchment, reachable or not. */
    private suspend fun checkPaired() {
        val paired = runCatching { capabilities.getCapability(WatchPaths.PHONE_CAPABILITY, CapabilityClient.FILTER_ALL).await().nodes.isNotEmpty() }
            .getOrNull() ?: return
        val had = prefs.getBoolean(HAD_PHONE, false)
        prefs.edit().putBoolean(HAD_PHONE, paired).apply()
        if (had && !paired) onPhoneGone()
    }

    /** 31m: the watch's link key, for the phone to seal read keys to. */
    suspend fun putLinkKey(key: WatchLinkKey) {
        runCatching {
            Wearable.getDataClient(context).putDataItem(PutDataRequest.create(WatchPaths.LINK_KEY).setData(WatchCodec.linkKey(key)).setUrgent()).await()
        }.onFailure { Log.i(TAG, "Link key not sent: ${it.message}") }
    }

    override suspend fun send(command: WatchCommand): WatchReply? {
        val node = phone.value ?: return null
        val id = UUID.randomUUID().toString()
        val reply = CompletableDeferred<WatchReply>()
        pending[id] = reply
        return try {
            val message = WatchCodec.command(id, command)
            messages.sendMessage(node.id, message.path, message.bytes).await()
            withTimeoutOrNull(REPLY_TIMEOUT_MS) { reply.await() }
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
        const val HAD_PHONE = "had-phone"
    }
}
