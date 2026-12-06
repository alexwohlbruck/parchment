package app.parchment.services.identity

import android.app.Activity
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.DerivedKeys
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.PasskeyPrf
import app.parchment.lib.identity.WrappedKmSlot
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.PrfOutput
import app.parchment.types.Passkey
import app.parchment.types.WrappedKeySlot
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException

/** Why an unlock refused; each maps to its own message. */
enum class UnlockProblem { NoIdentity, NoSlots, NoPrfOutput, NoSlotForPasskey, TamperedSlot, SeedMismatch }

class UnlockException(val problem: UnlockProblem) : Exception(problem.name)

/** Why a passkey ended up for sign-in only. */
enum class SlotProblem { PrfUnavailable, UploadFailed }

/** [passkey] is set when a new one was registered; [problem] is null when the slot was saved. */
class SlotResult(val passkey: Passkey? = null, val problem: SlotProblem? = null, val secondTap: Boolean = false)

/**
 * The web's passkey-slot.service.ts: recovery slots wrap the seed under a passkey's PRF output, so
 * tapping that passkey on any device unlocks the identity. The PRF output never leaves the device.
 */
class PasskeySlotService(private val auth: AuthService, private val identity: IdentityService) {
    /** Registers a passkey and builds its slot, asking for a second tap when the registration had no PRF. Null when cancelled. */
    suspend fun enrollNew(
        activity: Activity,
        server: String,
        userId: String,
        seed: ByteArray,
        keys: DerivedKeys,
        onSecondTap: () -> Unit,
    ): SlotResult? {
        val registered = auth.registerPasskey(activity, server) ?: return null
        var prf = registered.prf
        var secondTap = false
        if (prf == null) {
            onSecondTap()
            secondTap = true
            prf = try {
                auth.assertExistingPasskeyForPrf(activity, server, registered.passkey.id)?.prf
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val problem = if (prf == null) SlotProblem.PrfUnavailable else upload(server, userId, seed, keys, registered.passkey.id, prf)
        return SlotResult(registered.passkey, problem, secondTap)
    }

    /** Turns on recovery for a passkey the user already has. Null when cancelled. */
    suspend fun enrollExisting(activity: Activity, server: String, userId: String, seed: ByteArray, keys: DerivedKeys, credentialId: String): SlotResult? {
        val assertion = auth.assertExistingPasskeyForPrf(activity, server, credentialId) ?: return null
        val prf = assertion.prf ?: return SlotResult(problem = SlotProblem.PrfUnavailable)
        return SlotResult(problem = upload(server, userId, seed, keys, credentialId, prf))
    }

    /**
     * Unwraps the seed from the slot of the tapped passkey, or of [prefetched] when its credential has
     * one. Refuses a slot whose signature doesn't verify against the server's signing key, and a seed
     * whose keys aren't the server's. Null when cancelled.
     */
    suspend fun unlock(activity: Activity, server: String, userId: String, prefetched: PrfOutput? = null): ByteArray? {
        val signingKey = identity.identity(server).signingKey ?: throw UnlockException(UnlockProblem.NoIdentity)
        val slots = identity.slots(server).takeIf { it.isNotEmpty() } ?: throw UnlockException(UnlockProblem.NoSlots)
        val prf = prefetched?.takeIf { p -> slots.any { it.credentialId == p.credentialId } }
            ?: (auth.assertPasskeyForPrf(activity, server) ?: return null).let { assertion ->
                assertion.prf ?: throw UnlockException(UnlockProblem.NoPrfOutput)
            }
        val slot = slots.firstOrNull { it.credentialId == prf.credentialId } ?: throw UnlockException(UnlockProblem.NoSlotForPasskey)
        val seed = openSlot(slot, prf.output, userId, signingKey)
        try {
            identity.markSlotUsed(server, slot.credentialId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        return seed
    }

    private suspend fun upload(server: String, userId: String, seed: ByteArray, keys: DerivedKeys, credentialId: String, prf: PrfOutput): SlotProblem? =
        try {
            identity.uploadSlot(server, PasskeyPrf.buildSlot(seed, prf.output, userId, credentialId, keys.signing.privateKey))
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SlotProblem.UploadFailed
        }

    companion object {
        /** Verify, unwrap and check against the server's signing key, in that order. */
        fun openSlot(slot: WrappedKeySlot, prfOutput: ByteArray, userId: String, serverSigningKey: String): ByteArray {
            val wrapped = WrappedKmSlot(slot.credentialId, slot.wrappedKm, slot.wrapAlgo, slot.slotSignature)
            if (!PasskeyPrf.verifySlot(wrapped, userId, Base64Text.decode(serverSigningKey))) throw UnlockException(UnlockProblem.TamperedSlot)
            val seed = try {
                PasskeyPrf.unwrapSlot(wrapped, prfOutput, userId)
            } catch (_: GeneralSecurityException) {
                throw UnlockException(UnlockProblem.TamperedSlot)
            }
            if (Base64Text.encode(KeyDerivation.signingKeyPair(seed).publicKey) != serverSigningKey) throw UnlockException(UnlockProblem.SeedMismatch)
            return seed
        }
    }
}
