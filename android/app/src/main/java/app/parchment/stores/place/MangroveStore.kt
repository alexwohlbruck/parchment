package app.parchment.stores.place

import app.parchment.services.place.MangroveReviewService
import app.parchment.services.place.MangroveSession
import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSecrets
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * `stores/place/mangrove.store.ts`: the person's Mangrove signing session, in the encrypted secrets under their account,
 * since its token can sign reviews as them.
 */
class MangroveStore(private val secrets: SecureStore, private val service: MangroveReviewService) : AccountScoped {
    private val _session = MutableStateFlow<MangroveSession?>(null)
    val session: StateFlow<MangroveSession?> = _session.asStateFlow()
    private var accountId: String? = null

    val activeSession: MangroveSession? get() = _session.value?.takeIf { it.expiresAt > System.currentTimeMillis() }

    override suspend fun open(account: AccountSession) {
        accountId = account.account.id
        _session.value = read(account.account.id)
    }

    override fun close() {
        accountId = null
        _session.value = null
    }

    fun set(session: MangroveSession) {
        _session.value = session
        persist()
    }

    /** Drops the signing token's validity but keeps who the reviewer is, to find their reviews. */
    fun expire() {
        _session.value = _session.value?.copy(expiresAt = 0)
        persist()
    }

    /** Revokes [account]'s session at the signer before its secrets are wiped at sign-out. */
    suspend fun revoke(account: Account) {
        read(account.id)?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { service.revoke(it) }
    }

    private fun read(accountId: String) =
        secrets.read(AccountSecrets.mangrove(accountId))?.let { runCatching { json.decodeFromString<MangroveSession>(it) }.getOrNull() }

    private fun persist() {
        val key = AccountSecrets.mangrove(accountId ?: return)
        val session = _session.value
        if (session == null) secrets.remove(key) else secrets.write(key, json.encodeToString(MangroveSession.serializer(), session))
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
