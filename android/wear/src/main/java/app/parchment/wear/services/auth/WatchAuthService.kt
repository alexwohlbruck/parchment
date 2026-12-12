package app.parchment.wear.services.auth

import android.os.Build
import app.parchment.lib.api.ApiClient
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.WatchSession
import app.parchment.lib.watch.watchDeviceId
import app.parchment.wear.services.link.PhoneLink
import app.parchment.wear.stores.SessionStore
import app.parchment.wear.stores.WatchStore
import java.util.UUID

/** Sign-in and sign-out on the watch (31a): from the phone, with a code, and wiping everything on the way out. */
class WatchAuthService(
    private val api: ApiClient,
    private val sessions: SessionStore,
    private val store: WatchStore,
    private val phone: PhoneLink,
    private val defaultServer: String,
    private val appVersion: String,
    private val fallbackDeviceId: () -> String = { UUID.randomUUID().toString() },
    private val onWipe: () -> Unit = {},
) {
    val deviceCodes = DeviceCodeService(api) { defaultServer }

    val deviceId: String get() = phone.localNodeId.value?.let(::watchDeviceId) ?: fallbackDeviceId()

    val model: String get() = Build.MODEL

    /** Asks the phone for a session; the phone signs this watch in by sending one back. */
    suspend fun requestFromPhone(): WatchReply? = phone.send(WatchCommand.RequestSession(deviceId, model, appVersion))

    fun adoptGrant(grant: SessionGrant) = sessions.adopt(WatchSession(defaultServer, grant.token, grant.expiresAt, grant.sessionId))

    /** Ends this watch's session only (`DELETE /auth/sessions`); the phone stays signed in. */
    suspend fun signOut() {
        sessions.session.value?.let { session -> runCatching { api.send("DELETE", "/auth/sessions", server = session.server) } }
        wipe()
    }

    /** Sign-out on either device: the session, the context, pictures, glances and ongoing surfaces all go. */
    fun wipe() {
        sessions.clear()
        store.clear()
        onWipe()
    }
}
