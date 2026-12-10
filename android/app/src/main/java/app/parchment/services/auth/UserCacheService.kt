package app.parchment.services.auth

import app.parchment.services.realtime.RealtimeService
import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountScope
import kotlinx.coroutines.CancellationException

/**
 * The web's `clearAllUserCaches` and `signOut`, as one pipeline that also runs on a 401. Every
 * account-scoped store closes through [AccountScope]'s registry, so none can be forgotten.
 */
class UserCacheService(
    private val realtime: RealtimeService,
    private val accounts: AccountScope,
    private val auth: AuthService,
    private val sessions: DeviceStore,
    private val sessionCache: SessionCache,
    /** Ends what the account signed in to elsewhere, before its secrets go. */
    private val beforeWipe: suspend (Account) -> Unit = {},
) {
    /**
     * Ends [server]'s session and wipes [userId]'s account there. [notifyServer] is false after a 401,
     * since the session is already gone. Queued writes that haven't synced are lost, as on the web.
     */
    suspend fun signOut(server: String, userId: String?, notifyServer: Boolean) {
        realtime.disconnect()
        accounts.bumpGeneration()
        if (notifyServer) {
            try {
                auth.signOut(server)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        sessions.clearToken(server)
        accounts.close()
        if (userId != null) {
            val account = Account(server, userId)
            beforeWipe(account)
            accounts.wipe(account)
        }
        sessionCache.clear(server)
    }
}
