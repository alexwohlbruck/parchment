package app.parchment.lib.watch

import app.parchment.lib.outdoors.MarkedLocation
import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Data Layer paths and capabilities between the phone and the watch (31a, *The phone link*). */
object WatchPaths {
    const val WATCH_CAPABILITY = "parchment_watch"
    const val PHONE_CAPABILITY = "parchment_phone"
    const val SESSION = "/parchment/session"
    const val CONTEXT = "/parchment/context"
    const val GUIDANCE = "/parchment/guidance"
    const val SIGN_OUT = "/parchment/signOut"
    const val COMMAND = "/parchment/cmd/"
    const val REPLY = "/parchment/reply/"
    /** Friends' avatars, one `DataItem` per key with the PNG as its [IMAGE_ASSET] asset. */
    const val IMAGES = "/parchment/images/"
    const val IMAGE_ASSET = "image"
    /** The guided route's steps, sent once per route. */
    const val ROUTE = "/parchment/route"
    /** 31m: the watch's link key, put by the watch for the phone to seal read keys to. */
    const val LINK_KEY = "/parchment/linkKey"
    /** 31m: the sealed read keys ([WatchKeyEnvelope]), or their revocation, put by the phone. */
    const val KEYS = "/parchment/keys"
}

/** The watch's link key and its id, as the phone seals bundles to them. */
@Serializable
data class WatchLinkKey(val deviceId: String, val publicKey: String)

/** The watch's session: made by the phone (`POST /auth/sessions/companion`), a device code, or email sign-in. */
@Serializable
data class WatchSession(val server: String, val token: String, val expiresAt: String, val sessionId: String, val handle: String? = null)

@Serializable
data class WatchDestination(val name: String, val lat: Double, val lng: Double, val placeId: String? = null)

/** What the watch asks of the phone. Each is sent to `/parchment/cmd/<name>` and answered with a [WatchReply]. */
sealed interface WatchCommand {
    val name: String

    @Serializable
    data class RequestSession(val deviceId: String, val model: String, val appVersion: String) : WatchCommand {
        override val name get() = "requestSession"
    }

    @Serializable
    data class StartGuidance(val destination: WatchDestination, val mode: String) : WatchCommand {
        override val name get() = "startGuidance"
    }

    @Serializable
    data object EndGuidance : WatchCommand {
        override val name get() = "endGuidance"
    }

    @Serializable
    data class SetMuted(val muted: Boolean) : WatchCommand {
        override val name get() = "setMuted"
    }

    @Serializable
    data object RefreshContext : WatchCommand {
        override val name get() = "refreshContext"
    }

    @Serializable
    data class WatchActive(val active: Boolean) : WatchCommand {
        override val name get() = "watchActive"
    }

    /** A search or place opened on the watch, for the phone's encrypted recents (13d). */
    @Serializable
    data class AddRecent(val recent: WatchRecent) : WatchCommand {
        override val name get() = "addRecent"
    }

    /** A place marked on the watch, for the phone's private *Marked locations* collection (31n). */
    @Serializable
    data class AddMarkedLocation(val location: MarkedLocation) : WatchCommand {
        override val name get() = "addMarkedLocation"
    }

    /** Guidance moving to the receiver, either way (31k); the reply's `ok` is accepted or refused. */
    @Serializable
    data class Handoff(
        val route: WatchRouteSteps,
        val planId: String? = null,
        val progress: WatchProgress,
        val muted: Boolean = false,
        val voice: VoiceMode = VoiceMode.taps,
        val startedAt: Long,
    ) : WatchCommand {
        override val name get() = "handoff"
    }

    /** Share arrival (31o): the phone tells the chosen friends, through its own location sharing. */
    @Serializable
    data class ShareArrival(val arrival: WatchArrival) : WatchCommand {
        override val name get() = "shareArrival"
    }

    @Serializable
    data class Ownership(val owner: GuidanceOwner, val progress: WatchProgress? = null) : WatchCommand {
        override val name get() = "ownership"
    }
}

@Serializable
data class WatchProgress(val legIndex: Int = 0, val stepIndex: Int = 0, val distanceAlong: Double = 0.0)

@Serializable
enum class GuidanceOwner { phone, watch, none }

/** The watch's sound while it guides: voice and taps, taps only, or silent. */
@Serializable
enum class VoiceMode { all, taps, off }

@Serializable
enum class WatchError { needsPhone, signedOut, failed }

@Serializable
data class WatchReply(val ok: Boolean, val error: WatchError? = null)

/** A message as it crosses: its path and JSON bytes. */
class WatchMessage(val path: String, val bytes: ByteArray)

/** Encodes everything that crosses the phone link, so both ends read the same JSON. */
object WatchCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }

    fun <T> encode(serializer: KSerializer<T>, value: T): ByteArray = json.encodeToString(serializer, value).toByteArray()

    fun <T> decode(serializer: KSerializer<T>, bytes: ByteArray): T? = runCatching { json.decodeFromString(serializer, bytes.decodeToString()) }.getOrNull()

    fun context(context: WatchContext) = encode(WatchContext.serializer(), context)
    fun context(bytes: ByteArray) = decode(WatchContext.serializer(), bytes)

    fun guidance(state: WatchGuidanceState) = encode(WatchGuidanceState.serializer(), state)
    fun guidance(bytes: ByteArray) = decode(WatchGuidanceState.serializer(), bytes)

    fun session(session: WatchSession) = encode(WatchSession.serializer(), session)
    fun session(bytes: ByteArray) = decode(WatchSession.serializer(), bytes)

    fun steps(steps: WatchRouteSteps) = encode(WatchRouteSteps.serializer(), steps)
    fun steps(bytes: ByteArray) = decode(WatchRouteSteps.serializer(), bytes)

    fun keys(envelope: WatchKeyEnvelope) = encode(WatchKeyEnvelope.serializer(), envelope)
    fun keys(bytes: ByteArray) = decode(WatchKeyEnvelope.serializer(), bytes)

    fun linkKey(key: WatchLinkKey) = encode(WatchLinkKey.serializer(), key)
    fun linkKey(bytes: ByteArray) = decode(WatchLinkKey.serializer(), bytes)

    /** The command at `/parchment/cmd/<name>/<id>`; [id] routes the reply back. */
    fun command(id: String, command: WatchCommand): WatchMessage {
        val bytes = when (command) {
            is WatchCommand.RequestSession -> encode(WatchCommand.RequestSession.serializer(), command)
            is WatchCommand.StartGuidance -> encode(WatchCommand.StartGuidance.serializer(), command)
            is WatchCommand.SetMuted -> encode(WatchCommand.SetMuted.serializer(), command)
            is WatchCommand.WatchActive -> encode(WatchCommand.WatchActive.serializer(), command)
            is WatchCommand.AddRecent -> encode(WatchCommand.AddRecent.serializer(), command)
            is WatchCommand.AddMarkedLocation -> encode(WatchCommand.AddMarkedLocation.serializer(), command)
            is WatchCommand.Handoff -> encode(WatchCommand.Handoff.serializer(), command)
            is WatchCommand.Ownership -> encode(WatchCommand.Ownership.serializer(), command)
            is WatchCommand.ShareArrival -> encode(WatchCommand.ShareArrival.serializer(), command)
            WatchCommand.EndGuidance, WatchCommand.RefreshContext -> "{}".toByteArray()
        }
        return WatchMessage("${WatchPaths.COMMAND}${command.name}/$id", bytes)
    }

    /** The command and its id, or null for another path or a payload this version can't read. */
    fun command(path: String, bytes: ByteArray): Pair<String, WatchCommand>? {
        if (!path.startsWith(WatchPaths.COMMAND)) return null
        val (name, id) = path.removePrefix(WatchPaths.COMMAND).split('/').takeIf { it.size == 2 } ?: return null
        val command = when (name) {
            "requestSession" -> decode(WatchCommand.RequestSession.serializer(), bytes)
            "startGuidance" -> decode(WatchCommand.StartGuidance.serializer(), bytes)
            "endGuidance" -> WatchCommand.EndGuidance
            "setMuted" -> decode(WatchCommand.SetMuted.serializer(), bytes)
            "refreshContext" -> WatchCommand.RefreshContext
            "watchActive" -> decode(WatchCommand.WatchActive.serializer(), bytes)
            "addRecent" -> decode(WatchCommand.AddRecent.serializer(), bytes)
            "addMarkedLocation" -> decode(WatchCommand.AddMarkedLocation.serializer(), bytes)
            "handoff" -> decode(WatchCommand.Handoff.serializer(), bytes)
            "ownership" -> decode(WatchCommand.Ownership.serializer(), bytes)
            "shareArrival" -> decode(WatchCommand.ShareArrival.serializer(), bytes)
            else -> null
        } ?: return null
        return id to command
    }

    fun reply(id: String, reply: WatchReply) = WatchMessage("${WatchPaths.REPLY}$id", encode(WatchReply.serializer(), reply))

    fun reply(path: String, bytes: ByteArray): Pair<String, WatchReply>? {
        if (!path.startsWith(WatchPaths.REPLY)) return null
        return decode(WatchReply.serializer(), bytes)?.let { path.removePrefix(WatchPaths.REPLY) to it }
    }
}

/** The watch's device id for companion sessions: stable per Data Layer node, so a new session replaces its old one. */
fun watchDeviceId(nodeId: String): String = UUID.nameUUIDFromBytes("parchment-watch:$nodeId".toByteArray()).toString()
