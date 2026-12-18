package app.parchment.stores.identity

import android.app.Activity
import android.util.Log
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.DerivedKeys
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.RecoveryWords
import app.parchment.lib.identity.RecoveryWordsException
import app.parchment.services.auth.PrfOutput
import app.parchment.services.identity.IdentityService
import app.parchment.services.identity.KeysAlreadyRegisteredException
import app.parchment.services.identity.PasskeySlotService
import app.parchment.services.identity.PersonalBlobService
import app.parchment.services.identity.SeedStorage
import app.parchment.services.identity.SlotResult
import app.parchment.services.identity.StaleKeysException
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.SettingEntry
import app.parchment.types.Identity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json

/** Combines the server's identity with the seed on this device (13, *Identity states*). */
enum class IdentityStatus { Loading, Unavailable, NeedsSetup, NeedsRestore, OutOfSync, Ready }

data class IdentityState(
    val status: IdentityStatus = IdentityStatus.Loading,
    val identity: Identity? = null,
    /** Credentials with a recovery slot. */
    val slotIds: Set<String> = emptySet(),
    /** The base64 signing key the words were last confirmed for. */
    val wordsSavedFor: String? = null,
    /** Epoch ms before which the reminder stays hidden. */
    val remindAfter: Long? = null,
    /** This device's signing public key, when it has a seed. */
    val localSigningKey: String? = null,
) {
    val handle: String? get() = identity?.handle
    val alias: String? get() = handle?.substringBefore('@')?.takeIf { it.isNotEmpty() }
    val domain: String? get() = identity?.domain?.takeIf { it.isNotEmpty() }
    val wordsSaved: Boolean get() = wordsSavedFor != null && wordsSavedFor == identity?.signingKey

    fun reminderDue(now: Long): Boolean =
        status == IdentityStatus.Ready && !wordsSaved && (remindAfter == null || remindAfter <= now)
}

/** A setup in progress: nothing is stored until it completes. */
class PendingSetup(val seed: ByteArray, val keys: DerivedKeys, val words: List<String>)

/** What a restore with words can fail on, each with its own message. */
enum class RestoreProblem { OldKey, UnknownWord, WordCount, Checksum, Mismatch, Failed }

class RestoreResult(val problem: RestoreProblem? = null, val word: String? = null) {
    val success: Boolean get() = problem == null
}

/** Shown app-wide while and after a passkey sign-in restores the identity. */
enum class RestoreNotice { Restoring, Restored, Failed }

/**
 * The web's identity.store.ts; rotation, transfer and reset orchestrate through `KeyManagementStore`. Every phase reads the seed
 * through [seedForReading]; writes that seal with it go through [seedForWriting], which refuses while
 * out of sync.
 */
class IdentityStore(
    private val service: IdentityService,
    private val seeds: SeedStorage,
    private val slots: PasskeySlotService,
    private val blobs: PersonalBlobService,
    private val words: () -> RecoveryWords,
    private val clock: () -> Long = System::currentTimeMillis,
) : AccountScoped {
    private val _state = MutableStateFlow(IdentityState())
    val state: StateFlow<IdentityState> = _state.asStateFlow()

    private val _notice = MutableStateFlow<RestoreNotice?>(null)
    val notice: StateFlow<RestoreNotice?> = _notice.asStateFlow()

    private var account: AccountSession? = null
    private var seed: ByteArray? = null
    private var keys: DerivedKeys? = null
    private var stale = false
    private var loading = false
    private var unavailable = false

    var pending: PendingSetup? = null
        private set

    /** Paints from disk: the seed, the cached identity and the reminder state. */
    /** A debug launch's seed, held with no server check (`--es fixture-seed`). */
    var fixtureSeed: ByteArray? = null

    override suspend fun open(account: AccountSession) {
        this.account = account
        adoptSeed(fixtureSeed ?: seeds.load(account.account))
        val cached = account.documents.get(IDENTITY_DOCUMENT)?.let { runCatching { json.decodeFromString(Identity.serializer(), it) }.getOrNull() }
        val savedFor = account.settings.get(WORDS_SAVED_FOR)
        val remindAfter = account.settings.get(REMIND_AFTER)?.toLongOrNull()
        _state.update { it.copy(identity = cached, wordsSavedFor = savedFor, remindAfter = remindAfter) }
        loading = cached == null
        publish()
    }

    override fun close() {
        account = null
        adoptSeed(null)
        pending = null
        stale = false
        unavailable = false
        loading = false
        blobs.resetKeyVersion()
        _notice.value = null
        _state.value = IdentityState()
    }

    /** The bootstrap step (`initialize` and `verifyAndSyncKeys`): revocation, then reconciling keys. */
    suspend fun refresh() {
        val account = account ?: return
        // A fixture seed is trusted as is: the identity is read, but never checked for revocation or re-registered.
        if (fixtureSeed != null) {
            fetchIdentity(account)
            return finishLoading()
        }
        loading = true
        publish()
        val identity = fetchIdentity(account) ?: return finishLoading()
        if (seed != null && revoked(account)) adoptSeed(null)
        val local = keys
        stale = false
        if (local != null) {
            val signing = Base64Text.encode(local.signing.publicKey)
            val encryption = Base64Text.encode(local.encryption.publicKey)
            when {
                identity.signingKey == signing && identity.encryptionKey == encryption -> {}
                identity.signingKey == null || identity.encryptionKey == null -> runCatching {
                    service.registerKeys(account.server, local)
                    fetchIdentity(account)
                }
                else -> stale = true
            }
        }
        finishLoading()
    }

    /** The seed while ready or out of sync, so whatever still opens stays readable. */
    fun seedForReading(): ByteArray? = seed

    /** The seed for sealing new data; refused while out of sync. */
    fun seedForWriting(): ByteArray {
        if (stale) throw StaleKeysException()
        return seed ?: throw IllegalStateException("No identity on this device")
    }

    /** This device's X25519 private key while it has a seed, for opening share envelopes. */
    fun encryptionPrivateKey(): ByteArray? = keys?.encryption?.privateKey

    /** The keys for sealing to or signing as this user; refused while out of sync. */
    fun keysForWriting(): DerivedKeys {
        seedForWriting()
        return keys!!
    }

    /** Step 1 of setup: a fresh seed and its words, kept in memory only. */
    fun startSetup() {
        val seed = KeyDerivation.generateSeed()
        pending = PendingSetup(seed, KeyDerivation.allKeys(seed), words().fromSeed(seed))
    }

    fun cancelSetup() {
        pending = null
    }

    /** Registers the keys, stores the seed and refreshes. A 409 throws [KeysAlreadyRegisteredException]. */
    suspend fun completeSetup(checked: Boolean) {
        val account = account ?: error("No account is open")
        val setup = pending ?: error("No setup in progress")
        service.registerKeys(account.server, setup.keys)
        seeds.store(account.account, setup.seed)
        adoptSeed(setup.seed)
        stale = false
        pending = null
        fetchIdentity(account)
        publish()
        if (checked) markWordsSaved()
    }

    /** `importIdentityFromRecoveryWords`: parse, check against the server, store, register when it had no keys. */
    suspend fun restoreFromWords(input: String): RestoreResult {
        val account = account ?: return RestoreResult(RestoreProblem.Failed)
        val parsed = try {
            words().parse(input)
        } catch (e: RecoveryWordsException) {
            val problem = when (e.problem) {
                RecoveryWordsException.Problem.OldKey -> RestoreProblem.OldKey
                RecoveryWordsException.Problem.UnknownWord -> RestoreProblem.UnknownWord
                RecoveryWordsException.Problem.WordCount -> RestoreProblem.WordCount
                RecoveryWordsException.Problem.Checksum -> RestoreProblem.Checksum
            }
            return RestoreResult(problem, e.word)
        }
        return try {
            val derived = KeyDerivation.allKeys(parsed)
            val server = service.identity(account.server)
            if (server.signingKey != null && server.signingKey != Base64Text.encode(derived.signing.publicKey)) {
                return RestoreResult(RestoreProblem.Mismatch)
            }
            seeds.store(account.account, parsed)
            if (server.signingKey == null) service.registerKeys(account.server, derived)
            adoptSeed(parsed)
            stale = false
            fetchIdentity(account)
            publish()
            markWordsSaved()
            RestoreResult()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Restore failed", e)
            RestoreResult(RestoreProblem.Failed)
        }
    }

    /** Stores a seed that replaced this device's (a rotation or a transfer) and refreshes. Marks the words saved when [checked]. */
    suspend fun replaceSeed(seed: ByteArray, checked: Boolean = false) {
        val account = account ?: error("No account is open")
        seeds.store(account.account, seed)
        adoptSeed(seed)
        stale = false
        blobs.resetKeyVersion()
        fetchIdentity(account)
        publish()
        if (checked) markWordsSaved()
    }

    /** After a reset erased the identity: the seed goes, and the state reads Needs setup. */
    suspend fun forgetSeed() {
        val account = account ?: return
        seeds.clear(account.account)
        adoptSeed(null)
        stale = false
        blobs.resetKeyVersion()
        fetchIdentity(account)
        _state.update { it.copy(slotIds = emptySet()) }
        publish()
    }

    /** The words for this device's seed. */
    fun recoveryWords(): List<String>? = seed?.let { words().fromSeed(it) }

    /** Records the words as saved for this device's keys; false while out of sync. */
    fun markWordsSaved(): Boolean {
        val local = keys ?: return false
        if (stale) return false
        val signing = Base64Text.encode(local.signing.publicKey)
        _state.update { it.copy(wordsSavedFor = signing) }
        storeSetting(WORDS_SAVED_FOR, signing)
        return true
    }

    fun snoozeReminder() {
        val until = clock() + REMINDER_INTERVAL_MS
        _state.update { it.copy(remindAfter = until) }
        storeSetting(REMIND_AFTER, until.toString())
    }

    /** The account's `app.security`: which keys the words were saved for, and when the reminder may next show. */
    fun adoptSecurity(savedFor: String?, remindAfter: Long?) {
        _state.update { it.copy(wordsSavedFor = savedFor, remindAfter = remindAfter) }
        storeSetting(WORDS_SAVED_FOR, savedFor)
        storeSetting(REMIND_AFTER, remindAfter?.toString())
    }

    suspend fun isAliasAvailable(alias: String): Boolean {
        val account = account ?: return false
        if (alias.equals(_state.value.alias, ignoreCase = true)) return true
        return service.isAliasAvailable(account.server, alias)
    }

    /** `PATCH /users/me/alias`; throws with the server's message on failure. */
    suspend fun updateAlias(alias: String) {
        val account = account ?: error("No account is open")
        val update = service.updateAlias(account.server, alias)
        val identity = (_state.value.identity ?: Identity()).copy(handle = update.handle)
        _state.update { it.copy(identity = identity) }
        cacheIdentity(account, identity)
    }

    /** Keeps what it last knew when the server can't be asked. */
    suspend fun refreshSlots() {
        val account = account ?: return
        try {
            val ids = service.slots(account.server).map { it.credentialId }.toSet()
            _state.update { it.copy(slotIds = ids) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** Adds a passkey with a recovery slot, from setup (the pending seed) or Settings (the stored one). Null when cancelled. */
    suspend fun enrollPasskey(activity: Activity, onSecondTap: () -> Unit): SlotResult? {
        val account = account ?: error("No account is open")
        val (seed, keys) = pending?.let { it.seed to it.keys } ?: ((seed ?: error("No identity")) to keys!!)
        val result = slots.enrollNew(activity, account.server, account.account.userId, seed, keys, onSecondTap) ?: return null
        if (result.problem == null) result.passkey?.let { passkey -> _state.update { it.copy(slotIds = it.slotIds + passkey.id) } }
        return result
    }

    /** "Turn on recovery" for a passkey the user already has. Null when cancelled. */
    suspend fun enrollExistingPasskey(activity: Activity, credentialId: String): SlotResult? {
        val account = account ?: error("No account is open")
        val (seed, keys) = pending?.let { it.seed to it.keys } ?: ((seed ?: error("No identity")) to keys!!)
        val result = slots.enrollExisting(activity, account.server, account.account.userId, seed, keys, credentialId) ?: return null
        if (result.problem == null) _state.update { it.copy(slotIds = it.slotIds + credentialId) }
        return result
    }

    /** Unwraps the seed from a recovery slot and stores it. False when cancelled; throws `UnlockException` on refusal. */
    suspend fun unlockWithPasskey(activity: Activity, prefetched: PrfOutput? = null): Boolean {
        val account = account ?: error("No account is open")
        val unlocked = slots.unlock(activity, account.server, account.account.userId, prefetched) ?: return false
        seeds.store(account.account, unlocked)
        adoptSeed(unlocked)
        stale = false
        blobs.resetKeyVersion()
        fetchIdentity(account)
        publish()
        return true
    }

    /**
     * After a passkey sign-in: with no local seed and a slot on the account, unlock at once, in the same
     * tap when the sign-in returned a PRF output, otherwise with a second prompt.
     */
    suspend fun autoUnlockAfterSignIn(activity: Activity, prefetched: PrfOutput?) {
        refresh()
        if (seed != null) return
        refreshSlots()
        if (_state.value.slotIds.isEmpty()) return
        val secondTap = prefetched == null || prefetched.credentialId !in _state.value.slotIds
        if (secondTap) {
            kotlinx.coroutines.delay(SECOND_TAP_DELAY_MS)
            _notice.value = RestoreNotice.Restoring
        }
        _notice.value = try {
            if (unlockWithPasskey(activity, prefetched)) RestoreNotice.Restored.takeIf { secondTap } else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't restore after sign-in", e)
            RestoreNotice.Failed
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }

    private suspend fun fetchIdentity(account: AccountSession): Identity? = try {
        service.identity(account.server).also { identity ->
            if (this.account !== account) return null
            unavailable = false
            _state.update { it.copy(identity = identity) }
            cacheIdentity(account, identity)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        unavailable = _state.value.identity == null
        null
    }

    private suspend fun revoked(account: AccountSession): Boolean = try {
        seeds.checkRevocation(account.account)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private fun finishLoading() {
        loading = false
        publish()
    }

    private fun adoptSeed(seed: ByteArray?) {
        this.seed = seed
        keys = seed?.let(KeyDerivation::allKeys)
        _state.update { it.copy(localSigningKey = keys?.let { k -> Base64Text.encode(k.signing.publicKey) }) }
    }

    private fun publish() = _state.update { it.copy(status = statusOf(it.identity)) }

    private fun statusOf(identity: Identity?): IdentityStatus = when {
        identity == null -> if (loading && !unavailable) IdentityStatus.Loading else IdentityStatus.Unavailable
        seed == null -> if (identity.signingKey == null) IdentityStatus.NeedsSetup else IdentityStatus.NeedsRestore
        identity.signingKey == null -> IdentityStatus.NeedsSetup
        stale -> IdentityStatus.OutOfSync
        else -> IdentityStatus.Ready
    }

    private fun cacheIdentity(account: AccountSession, identity: Identity) =
        account.persist(IDENTITY_DOCUMENT) { account.documents.put(IDENTITY_DOCUMENT, json.encodeToString(Identity.serializer(), identity)) }

    private fun storeSetting(key: String, value: String?) {
        val account = account ?: return
        account.persist(key) { if (value == null) account.settings.remove(key) else account.settings.put(SettingEntry(key, value)) }
    }

    companion object {
        private const val TAG = "IdentityStore"
        const val IDENTITY_DOCUMENT = "identity"
        const val WORDS_SAVED_FOR = "app.security.recoveryWordsSavedFor"
        const val REMIND_AFTER = "app.security.recoveryWordsRemindAfter"
        const val REMINDER_INTERVAL_MS = 120L * 24 * 60 * 60 * 1000
        private const val SECOND_TAP_DELAY_MS = 250L
        private val json = Json { ignoreUnknownKeys = true }
    }
}
