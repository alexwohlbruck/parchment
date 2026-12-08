package app.parchment.stores.friends

import android.util.Log
import app.parchment.lib.identity.FriendPin
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.KeyPinning
import app.parchment.lib.identity.PinDecision
import app.parchment.lib.identity.PinStoreUnreadableException
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.Friendship
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A friend's keys this device trusts: pinned on first sight, or matching the pin. */
class TrustedFriendKeys(val signingKey: String, val encryptionKey: String)

/**
 * The web's friend-key-pins.store.ts. Every encrypt-to or verify-from a friend goes through [trustedKeys], so a key
 * the server swapped in is never used until the user accepts it. The pins are one sealed document on this device.
 */
class FriendKeyPinsStore(private val seed: () -> ByteArray?, private val clock: () -> Long = System::currentTimeMillis) : AccountScoped {
    private var session: AccountSession? = null
    private val mutex = Mutex()
    private val decisions = mutableMapOf<String, Pair<String, PinDecision>>()

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        decisions.clear()
    }

    /** The friend's keys, or null while they're unknown, the pins can't be read, or the keys changed since pinning. */
    suspend fun trustedKeys(friend: Friendship): TrustedFriendKeys? {
        val signing = friend.friendSigningKey
        val encryption = friend.friendEncryptionKey
        if (signing == null || encryption == null) return pinnedKeys(friend.friendHandle)
        return when (check(friend.friendHandle, signing, encryption)) {
            PinDecision.Pinned, PinDecision.Match -> TrustedFriendKeys(signing, encryption)
            else -> null
        }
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

    /** Forgets every pin, as a reset does. */
    suspend fun reset() = mutex.withLock {
        session?.documents?.remove(DOCUMENT)
        decisions.clear()
    }

    private suspend fun check(handle: String, signingKey: String, encryptionKey: String): PinDecision? {
        val key = Handle.canonical(handle)
        val fingerprint = "$signingKey|$encryptionKey"
        decisions[key]?.takeIf { it.first == fingerprint }?.let { return it.second }
        return mutex.withLock {
            try {
                val pins = load().toMutableMap()
                val decision = KeyPinning.comparePin(pins[key], signingKey, encryptionKey)
                if (decision == PinDecision.Pinned) {
                    pins[key] = FriendPin(handle, signingKey, encryptionKey, clock())
                    save(pins)
                }
                decisions[key] = fingerprint to decision
                decision
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Couldn't check a friend's key pin", e)
                null
            }
        }
    }

    private suspend fun pinnedKeys(handle: String): TrustedFriendKeys? = mutex.withLock {
        try {
            load()[Handle.canonical(handle)]?.let { TrustedFriendKeys(it.signingKey, it.encryptionKey) }
        } catch (_: PinStoreUnreadableException) {
            null
        }
    }

    private suspend fun load(): Map<String, FriendPin> {
        val session = session ?: error("No account is open")
        val envelope = session.documents.get(DOCUMENT) ?: return emptyMap()
        return KeyPinning.open(envelope, seed() ?: error("No identity on this device"))
    }

    private suspend fun save(pins: Map<String, FriendPin>) {
        val session = session ?: return
        session.documents.put(DOCUMENT, KeyPinning.seal(pins, seed() ?: error("No identity on this device")))
    }

    private companion object {
        const val TAG = "FriendKeyPins"
        const val DOCUMENT = "parchment-friend-pins"
    }
}
