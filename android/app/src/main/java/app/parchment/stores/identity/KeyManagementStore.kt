package app.parchment.stores.identity

import android.app.Activity
import android.util.Log
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.DeviceTransfer
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.KeyPair
import app.parchment.lib.identity.PasskeyPrf
import app.parchment.lib.identity.RecoveryWords
import app.parchment.lib.identity.TransferQrPayload
import app.parchment.lib.identity.rotation.RotationPlan
import app.parchment.lib.identity.rotation.RotationSource
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.PasskeyService
import app.parchment.services.identity.IdentityService
import app.parchment.services.identity.KeyManagementService
import app.parchment.services.identity.TransferSession
import app.parchment.services.library.SharingService
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.AccountSession
import app.parchment.stores.friends.FriendKeyPinsStore
import app.parchment.stores.friends.FriendsStore
import app.parchment.types.CollectionScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The rotation's progress lines (`friends.rotateKeys.progress.*`), with their counts. */
sealed interface RotationPhase {
    data object Starting : RotationPhase
    data object Listing : RotationPhase
    data class Blob(val type: String, val index: Int, val total: Int) : RotationPhase
    data class Collection(val index: Int, val total: Int) : RotationPhase
    data class Slot(val index: Int, val total: Int) : RotationPhase
    data object ConfirmingWords : RotationPhase
    data object Committing : RotationPhase
    data object StoringSeed : RotationPhase
    data class Done(val version: Int) : RotationPhase
}

/** A slot the rotation couldn't re-seal, so that passkey no longer unlocks the keys. */
data class UnsealedSlot(val credentialId: String, val reason: String?)

/** Rotation was backed out of at the new words; nothing changed. */
class RotationCancelledException : Exception("Rotation cancelled")

/** Why a transfer stopped, each with its `transferDevice.errors.*` message. */
enum class TransferProblem(val key: String) {
    SessionStart("settings.identity.transferDevice.errors.sessionStart"),
    SessionExpired("settings.identity.transferDevice.errors.sessionExpired"),
    Polling("settings.identity.transferDevice.errors.polling"),
    NoServerIdentity("settings.identity.transferDevice.errors.noServerIdentity"),
    SeedMismatch("settings.identity.transferDevice.errors.seedMismatch"),
    OpenFailed("settings.identity.transferDevice.errors.openFailed"),
    NoSeed("settings.identity.transferDevice.errors.noSeed"),
    SealUploadFailed("settings.identity.transferDevice.errors.sealUploadFailed"),
}

class TransferException(val problem: TransferProblem, val serverMessage: String? = null) : Exception(problem.name)

/** A receiver's session: its ephemeral key pair and what the QR shows. */
class ReceivingTransfer(val sessionId: String, val keys: KeyPair) {
    val qr: TransferQrPayload get() = TransferQrPayload(sessionId, Base64Text.encode(keys.publicKey))
}

/** How a reset proves it's the account holder. */
sealed interface ResetStepUp {
    class Passkey(val optionsJson: String) : ResetStepUp
    data object Email : ResetStepUp
}

/**
 * The web's key-rotation orchestrator (`rotateMasterKey`), device transfer and identity reset. Each works on the open
 * account; the seed changes only through [IdentityStore], with the friend pins carried across.
 */
class KeyManagementStore(
    private val scope: CoroutineScope,
    private val accounts: AccountScope,
    private val service: KeyManagementService,
    private val sharing: SharingService,
    private val identityService: IdentityService,
    private val auth: AuthService,
    private val passkeys: PasskeyService,
    private val identity: IdentityStore,
    private val friends: FriendsStore,
    private val pins: FriendKeyPinsStore,
    private val words: () -> RecoveryWords,
    private val afterReset: suspend () -> Unit,
) {
    /**
     * Rotates to a fresh seed. Every record must open under the old one or nothing is sent. [confirmWords] shows the new
     * words and returns whether the check passed, or null when backed out. Returns the slots that couldn't be re-sealed.
     */
    suspend fun rotate(activity: Activity, onProgress: (RotationPhase) -> Unit, confirmWords: suspend (List<String>) -> Boolean?): List<UnsealedSlot> {
        val session = session()
        val server = session.server
        val userId = session.account.userId
        val oldSeed = identity.seedForWriting()
        val expected = service.kmVersion(server)
        onProgress(RotationPhase.Starting)
        val newSeed = KeyDerivation.generateSeed()
        val newKeys = KeyDerivation.allKeys(newSeed)

        onProgress(RotationPhase.Listing)
        val blobs = service.blobs(server)
        blobs.forEachIndexed { i, (type, _) -> onProgress(RotationPhase.Blob(type, i + 1, blobs.size)) }
        val collections = service.ownedCollections(server)
        val points = collections.filter { it.scheme == CollectionScheme.USER_E2EE }.mapIndexed { i, collection ->
            onProgress(RotationPhase.Collection(i + 1, collections.size))
            collection.id to service.points(server, collection.id)
        }.toMap()
        friends.refresh()
        val friendKeys = friends.friends.value.mapNotNull { friend ->
            pins.trustedKeys(friend)?.let { Handle.canonical(friend.friendHandle) to Base64Text.decode(it.encryptionKey) }
        }.toMap()
        val records = RotationPlan.prepare(
            RotationSource(
                userId = userId,
                oldSeed = oldSeed,
                newSeed = newSeed,
                blobs = blobs,
                collections = collections,
                points = points,
                routes = service.sealedRows(server, "library/routes"),
                canvases = service.sealedRows(server, "library/canvases"),
                trips = service.sealedRows(server, "library/trips"),
                outgoing = sharing.outgoing(server),
                incoming = sharing.incoming(server),
                friendKeys = friendKeys,
            ),
        )

        val slots = identityService.slots(server)
        val sealedSlots = mutableListOf<JsonObject>()
        val unsealed = mutableListOf<UnsealedSlot>()
        slots.forEachIndexed { i, slot ->
            onProgress(RotationPhase.Slot(i + 1, slots.size))
            val prf = try {
                auth.assertExistingPasskeyForPrf(activity, server, slot.credentialId)?.prf
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (prf == null) return@forEachIndexed run { unsealed += UnsealedSlot(slot.credentialId, "no-prf") }
            val built = PasskeyPrf.buildSlot(newSeed, prf.output, userId, slot.credentialId, newKeys.signing.privateKey)
            sealedSlots += JsonObject(
                linkedMapOf(
                    "credentialId" to JsonPrimitive(built.credentialId),
                    "wrappedKm" to JsonPrimitive(built.wrappedKm),
                    "wrapAlgo" to JsonPrimitive(built.wrapAlgo),
                    "slotSignature" to JsonPrimitive(built.slotSignature),
                ),
            )
        }

        onProgress(RotationPhase.ConfirmingWords)
        val checked = confirmWords(words().fromSeed(newSeed)) ?: throw RotationCancelledException()

        onProgress(RotationPhase.Committing)
        val body = linkedMapOf<String, JsonElement>("expectedCurrent" to JsonPrimitive(expected))
        body += RotationPlan.publicKeys(newSeed)
        body += records
        body["slots"] = JsonArray(sealedSlots)
        body["recoveryKeyConfirmed"] = JsonPrimitive(true)
        val version = service.commit(server, body)

        onProgress(RotationPhase.StoringSeed)
        try {
            pins.keepAcrossSeedChange { identity.replaceSeed(newSeed, checked) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Rotated, but couldn't store the new seed on this device", e)
            identity.refresh()
        }
        onProgress(RotationPhase.Done(version))
        return unsealed
    }

    /** Receiver step 1: an ephemeral key pair and a session the QR names. */
    suspend fun startReceiving(): ReceivingTransfer {
        val session = session()
        val private = KeyDerivation.generateSeed()
        val keys = KeyPair(KeyDerivation.x25519PublicKey(private), private)
        return try {
            ReceivingTransfer(service.startTransfer(session.server, Base64Text.encode(keys.publicKey)).sessionId, keys)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw TransferException(TransferProblem.SessionStart)
        }
    }

    /** One poll: the session once the sender uploaded, or null while it hasn't (425). */
    suspend fun poll(transfer: ReceivingTransfer): TransferSession? {
        val session = session()
        return try {
            service.transferSession(session.server, transfer.sessionId).takeIf { it.payload != null }
        } catch (e: app.parchment.lib.api.ApiException) {
            if (e.status == 425 || e.status == 404) null else throw TransferException(TransferProblem.Polling)
        }
    }

    fun matchingCode(transfer: ReceivingTransfer, uploaded: TransferSession): String =
        DeviceTransfer.deriveSas(transfer.keys.publicKey, Base64Text.decode(uploaded.senderEphemeralPub!!), transfer.sessionId)

    /** Receiver's last step, after the codes matched: verify, open, check against the server's key, store. */
    suspend fun unseal(transfer: ReceivingTransfer, uploaded: TransferSession) {
        val session = session()
        val signingKey = identityService.identity(session.server).signingKey ?: throw TransferException(TransferProblem.NoServerIdentity)
        val seed = try {
            DeviceTransfer.openSeed(uploaded.payload!!, transfer.keys.privateKey, transfer.keys.publicKey, transfer.sessionId, Base64Text.decode(signingKey))
        } catch (e: Exception) {
            throw TransferException(TransferProblem.OpenFailed)
        }
        if (Base64Text.encode(KeyDerivation.signingKeyPair(seed).publicKey) != signingKey) throw TransferException(TransferProblem.SeedMismatch)
        try {
            pins.keepAcrossSeedChange { identity.replaceSeed(seed) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw TransferException(TransferProblem.OpenFailed)
        }
    }

    /** Fire and forget, outliving the sheet that cancelled. */
    fun cancel(sessionId: String) {
        val session = accounts.current.value ?: return
        scope.launch { runCatching { service.cancelTransfer(session.server, sessionId) } }
    }

    /** Sender: seals this device's seed for the scanned receiver and uploads it. Returns the 6-digit code. */
    suspend fun send(qr: TransferQrPayload): String {
        val session = session()
        val seed = identity.seedForReading() ?: throw TransferException(TransferProblem.NoSeed)
        val identityKey = KeyDerivation.signingKeyPair(seed).privateKey
        val receiverPub = Base64Text.decode(qr.receiverPub)
        val ephemeralPrivate = KeyDerivation.generateSeed()
        val ephemeralPublic = KeyDerivation.x25519PublicKey(ephemeralPrivate)
        val payload = DeviceTransfer.sealSeed(seed, ephemeralPrivate, ephemeralPublic, receiverPub, qr.sessionId, identityKey)
        try {
            service.uploadTransfer(session.server, qr.sessionId, payload)
        } catch (e: CancellationException) {
            throw e
        } catch (e: app.parchment.lib.api.ApiException) {
            throw TransferException(TransferProblem.SealUploadFailed, e.serverMessage)
        } catch (_: Exception) {
            throw TransferException(TransferProblem.SealUploadFailed)
        }
        return DeviceTransfer.deriveSas(receiverPub, ephemeralPublic, qr.sessionId)
    }

    /** Asks the server how a reset proves it's the account holder; [email] asks for a code even with a passkey. */
    suspend fun resetStepUp(email: Boolean = false): ResetStepUp {
        val answer = service.resetStepUp(session().server, email)
        val options = answer["options"]
        return if (answer["method"]?.jsonPrimitive?.contentOrNull == "passkey" && options != null) ResetStepUp.Passkey(options.toString()) else ResetStepUp.Email
    }

    /** Runs the passkey assertion for a reset. Null when dismissed. */
    suspend fun resetPasskeyProof(activity: Activity, optionsJson: String): JsonElement? =
        passkeys.authenticate(activity, optionsJson)?.let { Json.parseToJsonElement(it) }

    /** Erases the identity and every encrypted record on the server, then this device's seed and decrypted caches. */
    suspend fun reset(code: String? = null, passkey: JsonElement? = null) {
        val proof = buildMap<String, JsonElement> {
            code?.let { put("code", JsonPrimitive(it)) }
            passkey?.let { put("passkey", it) }
        }
        service.reset(session().server, proof)
        pins.reset()
        identity.forgetSeed()
        afterReset()
    }

    private var rotateRequested = false

    /** `requestRotateKeys`: the next Encryption keys section to show opens the rotate sheet. */
    fun requestRotate() {
        rotateRequested = true
    }

    fun consumeRotateRequest(): Boolean = rotateRequested.also { rotateRequested = false }

    private fun session(): AccountSession = accounts.current.value ?: error("No account is open")

    private companion object {
        const val TAG = "KeyManagement"
    }
}
