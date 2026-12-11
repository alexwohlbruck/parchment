package app.parchment.stores.friends

import app.parchment.lib.identity.FriendPin
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.KeyPinning
import app.parchment.lib.identity.PinDecision
import app.parchment.lib.identity.PinStoreUnreadableException
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.Friendship
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A friend's keys this device trusts: pinned on first sight, or matching the pin. */
class TrustedFriendKeys(val signingKey: String, val encryptionKey: String)

enum class PinStatus { Pinned, Match, Mismatch, Unavailable, Unreadable }

/** What the last check found for one friend's current keys. */
data class PinRecord(val keys: String, val status: PinStatus, val verified: Boolean)

/**
 * The web's friend-key-pins.store.ts. Every encrypt-to or verify-from a friend goes through [trustedKeys], so a key
 * the server swapped in is never used until the user accepts it. The pins sit sealed in the account's `friends:pins`
 * document; an unreadable store blocks everything rather than starting empty.
 */
class FriendKeyPinsStore(private val seed: () -> ByteArray?, private val clock: () -> Long = System::currentTimeMillis) : AccountScoped {
    private var session: AccountSession? = null
    private val mutex = Mutex()

    private val _records = MutableStateFlow<Map<String, PinRecord>>(emptyMap())
    val records: StateFlow<Map<String, PinRecord>> = _records.asStateFlow()

    private val _unreadable = MutableStateFlow(false)
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    /** Debug fixture: records shown without a store behind them. */
    var fixture: Map<String, PinRecord>? = null
        set(value) {
            field = value
            value?.let { _records.value = it }
        }

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        _records.value = fixture ?: emptyMap()
        _unreadable.value = false
    }

    fun record(handle: String): PinRecord? = _records.value[Handle.canonical(handle)]

    /** The friend's keys, or null while they're unknown, unreadable or changed. A cached friend has no keys, so its pin stands in. */
    suspend fun trustedKeys(friend: Friendship): TrustedFriendKeys? {
        val signing = friend.friendSigningKey
        val encryption = friend.friendEncryptionKey
        if (signing == null || encryption == null) return pinnedKeys(friend.friendHandle)
        return when (check(friend)) {
            PinStatus.Pinned, PinStatus.Match -> TrustedFriendKeys(signing, encryption)
            else -> null
        }
    }

    suspend fun check(friend: Friendship): PinStatus {
        val signing = friend.friendSigningKey ?: return PinStatus.Unavailable
        val encryption = friend.friendEncryptionKey ?: return PinStatus.Unavailable
        val key = Handle.canonical(friend.friendHandle)
        val fingerprint = "$signing|$encryption"
        fixture?.let { return it[key]?.status ?: PinStatus.Match }
        _records.value[key]?.takeIf { it.keys == fingerprint && it.status != PinStatus.Unavailable && it.status != PinStatus.Unreadable }?.let { return it.status }
        return mutex.withLock {
            val record = try {
                val pins = load().toMutableMap()
                val decision = KeyPinning.comparePin(pins[key], signing, encryption)
                if (decision == PinDecision.Pinned) {
                    pins[key] = FriendPin(friend.friendHandle, signing, encryption, clock())
                    save(pins)
                }
                PinRecord(fingerprint, decision.status, pins[key]?.verified ?: false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PinRecord(fingerprint, noteFailure(e), false)
            }
            _records.update { it + (key to record) }
            record.status
        }
    }

    suspend fun checkAll(friends: List<Friendship>) = friends.forEach { check(it) }

    /** "Numbers match": the friend's current keys replace the pin, verified. */
    suspend fun acceptKeys(friend: Friendship) {
        val signing = friend.friendSigningKey ?: return
        val encryption = friend.friendEncryptionKey ?: return
        val key = Handle.canonical(friend.friendHandle)
        mutex.withLock {
            val pins = load().toMutableMap()
            pins[key] = FriendPin(friend.friendHandle, signing, encryption, clock(), verified = true)
            save(pins)
            _records.update { it + (key to PinRecord("$signing|$encryption", PinStatus.Match, true)) }
        }
    }

    suspend fun markVerified(friend: Friendship) {
        val key = Handle.canonical(friend.friendHandle)
        mutex.withLock {
            val pins = load().toMutableMap()
            val pin = pins[key] ?: return
            pins[key] = pin.copy(verified = true)
            save(pins)
            _records.update { records -> records[key]?.let { records + (key to it.copy(verified = true)) } ?: records }
        }
    }

    /** After this user removed the friend, so adding them back starts fresh. */
    suspend fun forget(handle: String) {
        val key = Handle.canonical(handle)
        mutex.withLock {
            _records.update { it - key }
            try {
                val pins = load().toMutableMap()
                if (pins.remove(key) != null) save(pins)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                noteFailure(e)
            }
        }
    }

    /** Retry: read the store again and check every friend. */
    suspend fun recheck(friends: List<Friendship>) {
        _records.value = emptyMap()
        _unreadable.value = false
        checkAll(friends)
    }

    /** Start over: forget the sealed blob, then pin everyone's current keys. */
    suspend fun resetAll(friends: List<Friendship>) {
        reset()
        checkAll(friends)
    }

    /** Re-seals the pins under whichever seed [swap] leaves stored. An unreadable store is left as it was. */
    suspend fun keepAcrossSeedChange(swap: suspend () -> Unit) = mutex.withLock {
        val pins = try {
            load()
        } catch (_: PinStoreUnreadableException) {
            emptyMap()
        }
        swap()
        if (pins.isNotEmpty()) save(pins)
    }

    /** Forgets every pin, as a reset or Start over does. */
    suspend fun reset() = mutex.withLock {
        session?.documents?.remove(DOCUMENT)
        session?.documents?.remove(LEGACY_DOCUMENT)
        _records.value = emptyMap()
        _unreadable.value = false
    }

    private suspend fun pinnedKeys(handle: String): TrustedFriendKeys? = mutex.withLock {
        try {
            load()[Handle.canonical(handle)]?.let { TrustedFriendKeys(it.signingKey, it.encryptionKey) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            noteFailure(e)
            null
        }
    }

    private fun noteFailure(e: Exception): PinStatus {
        if (e !is PinStoreUnreadableException) return PinStatus.Unavailable
        _unreadable.value = true
        return PinStatus.Unreadable
    }

    private suspend fun load(): Map<String, FriendPin> {
        val session = session ?: error("No account is open")
        val envelope = session.documents.get(DOCUMENT) ?: session.documents.get(LEGACY_DOCUMENT) ?: return emptyMap()
        return KeyPinning.open(envelope, seed() ?: error("No identity on this device"))
    }

    private suspend fun save(pins: Map<String, FriendPin>) {
        val session = session ?: return
        session.documents.put(DOCUMENT, KeyPinning.seal(pins, seed() ?: error("No identity on this device")))
        session.documents.remove(LEGACY_DOCUMENT)
    }

    private val PinDecision.status
        get() = when (this) {
            PinDecision.Pinned -> PinStatus.Pinned
            PinDecision.Match -> PinStatus.Match
            PinDecision.Mismatch -> PinStatus.Mismatch
        }

    companion object {
        const val DOCUMENT = "friends:pins"

        /** Where 13g kept the pins before 22 named the document. */
        private const val LEGACY_DOCUMENT = "parchment-friend-pins"
    }
}
