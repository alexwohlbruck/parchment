package app.parchment.wear.stores

import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchSession
import app.parchment.services.storage.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The watch's own session (31a *Watch sessions*), sealed with a Keystore key in app-private storage. */
class SessionStore(private val secure: SecureStore) {
    private val _session = MutableStateFlow(read())
    val session: StateFlow<WatchSession?> = _session.asStateFlow()

    fun adopt(session: WatchSession) {
        secure.write(KEY, WatchCodec.session(session).decodeToString())
        _session.value = session
    }

    fun clear() {
        secure.remove(KEY)
        _session.value = null
    }

    /** Only the server the session came from gets its token. */
    fun token(server: String): String? = _session.value?.takeIf { it.server.trimEnd('/') == server.trimEnd('/') }?.token

    private fun read(): WatchSession? = secure.read(KEY)?.let { WatchCodec.session(it.toByteArray()) }

    private companion object {
        const val KEY = "session"
    }
}
