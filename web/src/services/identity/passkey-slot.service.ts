import { api } from '@/lib/api'
import {
  deriveAllKeys,
  exportPublicKey,
  importPublicKey,
  type DerivedKeys,
} from '@/lib/identity/key-derivation'
import { storeSeed } from '@/lib/identity/key-storage'
import {
  buildWrappedKmSlot,
  unwrapKmFromSlot,
  verifyWrappedKmSlot,
  type WrappedKmSlot,
} from '@/lib/identity/passkey-prf'
import {
  extractPrfOutputFromAssertion,
  extractPrfOutputFromRegistration,
} from '@/lib/identity/passkey-prf-support'
import type { PrfExtensionResponse } from '@/lib/identity/passkey-prf-support'
import { fetchIdentityFromServer } from '@/services/identity/identity.service'

/**
 * List the user's existing passkey-PRF wrapped K_m slots on the server.
 * Each slot corresponds to one passkey that can unwrap the seed on this
 * (or any) device. Requires an authenticated session. Throws when the
 * server can't be asked, so an outage never reads as "no passkeys".
 */
export async function fetchWrappedKeySlots(): Promise<WrappedKmSlot[]> {
  try {
    const response = await api.get<{ slots: WrappedKmSlot[] }>(
      '/users/me/wrapped-keys',
    )
    return response.data.slots ?? []
  } catch (err: any) {
    if (err?.response?.status === 404) return []
    throw err
  }
}

/**
 * Enroll a passkey AND build+upload a wrapped-K_m slot for it.
 *
 * Fast path (SINGLE biometric tap) — supported by iCloud Keychain,
 * Chrome 132+ macOS, Chrome 147+ Windows, modern Android platform
 * authenticators:
 *   1. Registration with `extensions.prf.eval.first = <salt>`. The
 *      authenticator evaluates PRF in-band and returns the output on
 *      the creation response. Done.
 *
 * Slow path (TWO taps) — older FIDO2 security keys, and providers that
 * only evaluate PRF on sign-in (Samsung Pass):
 *   1. Registration as above, with no `results.first`.
 *   2. Follow-up assertion scoped to the just-registered credential,
 *      which triggers a second biometric. Caller gets notified via
 *      `onSecondTapNeeded` so it can show an explanatory toast.
 *
 * The follow-up runs whatever `prf.enabled` says: providers report it
 * wrongly in both directions, so only an assertion settles it. With no
 * output from either, return `{ reason: 'prf-unavailable' }`; the
 * passkey is registered sign-in-only.
 */
export async function enrollPasskeySlot(params: {
  passkeyName: string
  seed: Uint8Array
  keys: DerivedKeys
  userId: string
  registerPasskey: (name: string) => Promise<{
    passkey: { id: string }
    attestationResponse: unknown
  }>
  assertExistingPasskeyForPrf: (credentialId: string) => Promise<unknown>
  /**
   * Fired between the first and second ceremony if a follow-up
   * assertion is needed. UI can show a toast/alert so the user
   * understands why they're being prompted again.
   */
  onSecondTapNeeded?: () => void
}): Promise<{
  slotCreated: boolean
  passkeyId: string
  reason?: 'prf-unavailable' | 'enroll-failed'
  secondTapUsed?: boolean
}> {
  const { passkey, attestationResponse } = await params.registerPasskey(
    params.passkeyName,
  )

  const regResponse = attestationResponse as PrfExtensionResponse

  // Fast path: PRF output came back in-band.
  let prfOutput: Uint8Array | null =
    extractPrfOutputFromRegistration(regResponse)
  let secondTapUsed = false

  if (!prfOutput) {
    params.onSecondTapNeeded?.()
    secondTapUsed = true
    try {
      const assertion = await params.assertExistingPasskeyForPrf(passkey.id)
      prfOutput = extractPrfOutputFromAssertion(
        assertion as PrfExtensionResponse,
      )
    } catch {
      // Cancelled, or a provider that rejects PRF outright. The passkey
      // is still registered — treat as sign-in-only.
    }
  }

  if (!prfOutput) {
    return {
      slotCreated: false,
      passkeyId: passkey.id,
      reason: 'prf-unavailable',
      secondTapUsed,
    }
  }

  try {
    const slot = await buildWrappedKmSlot({
      seed: params.seed,
      prfOutput,
      userId: params.userId,
      credentialId: passkey.id,
      identitySigningPrivateKey: params.keys.signing.privateKey,
    })

    await api.post('/users/me/wrapped-keys', {
      credentialId: slot.credentialId,
      wrappedKm: slot.wrappedKm,
      wrapAlgo: slot.wrapAlgo,
      slotSignature: slot.slotSignature,
    })

    return { slotCreated: true, passkeyId: passkey.id, secondTapUsed }
  } catch {
    return {
      slotCreated: false,
      passkeyId: passkey.id,
      reason: 'enroll-failed',
      secondTapUsed,
    }
  }
}

/**
 * Enable recovery on a passkey that was registered BEFORE the user had a
 * recovery slot (either pre-dates the PRF feature or was registered
 * sign-in-only). The user taps the existing passkey; if the authenticator
 * emits a PRF output, we build + POST a slot for it. If PRF isn't
 * supported by that credential, we report so the UI can suggest
 * registering a fresh passkey instead.
 *
 * Takes no seed argument — caller provides everything via the existing
 * identity store state (mirrors `enrollPasskeySlot`).
 */
export async function enrollExistingPasskeyAsSlot(params: {
  credentialId: string
  seed: Uint8Array
  keys: DerivedKeys
  userId: string
  assertExistingPasskeyForPrf: (credentialId: string) => Promise<unknown>
}): Promise<{
  slotCreated: boolean
  reason?: 'prf-unavailable' | 'assertion-failed' | 'upload-failed'
}> {
  let assertion: unknown
  try {
    assertion = await params.assertExistingPasskeyForPrf(params.credentialId)
  } catch {
    return { slotCreated: false, reason: 'assertion-failed' }
  }

  const prfOutput = extractPrfOutputFromAssertion(
    assertion as PrfExtensionResponse,
  )
  if (!prfOutput) {
    return { slotCreated: false, reason: 'prf-unavailable' }
  }

  try {
    const slot = await buildWrappedKmSlot({
      seed: params.seed,
      prfOutput,
      userId: params.userId,
      credentialId: params.credentialId,
      identitySigningPrivateKey: params.keys.signing.privateKey,
    })
    await api.post('/users/me/wrapped-keys', {
      credentialId: slot.credentialId,
      wrappedKm: slot.wrappedKm,
      wrapAlgo: slot.wrapAlgo,
      slotSignature: slot.slotSignature,
    })
    return { slotCreated: true }
  } catch {
    return { slotCreated: false, reason: 'upload-failed' }
  }
}

/**
 * Recover the seed on a new device by asserting against one of the
 * user's PRF-enabled passkeys. Caller must already be signed in (OTP
 * or a plain passkey auth) so the session exists and the server knows
 * which user's salt + slot list to return.
 *
 * Returns the seed on success. Throws with a specific reason on failure
 * so the caller can route to the typed-recovery-words fallback with an
 * accurate error message.
 */
export async function unlockSeedWithPasskey(params: {
  assertPasskeyForPrf: () => Promise<unknown>
  /**
   * Optional: if the caller ALREADY has a PRF output + credentialId
   * from an earlier ceremony (e.g. from the sign-in assertion itself
   * now that PRF is wired into the authenticate options), pass them
   * here to skip the biometric tap entirely. If the pre-captured
   * output can't open any slot (wrong credential), we still fall back
   * to a fresh assertion rather than failing hard.
   */
  prefetched?: {
    credentialId: string
    prfOutput: Uint8Array
  }
}): Promise<Uint8Array> {
  const serverIdentity = await fetchIdentityFromServer()
  if (!serverIdentity?.signingKey) {
    throw new Error('No federation identity on server to recover against')
  }
  const slots = await fetchWrappedKeySlots()
  if (slots.length === 0) {
    throw new Error('No passkey recovery slots available for this account')
  }

  let credentialId: string
  let prfOutput: Uint8Array | null = null

  if (
    params.prefetched &&
    slots.some(s => s.credentialId === params.prefetched!.credentialId)
  ) {
    credentialId = params.prefetched.credentialId
    prfOutput = params.prefetched.prfOutput
  } else {
    const assertion =
      (await params.assertPasskeyForPrf()) as PrfExtensionResponse & {
        id: string
      }
    prfOutput = extractPrfOutputFromAssertion(assertion)
    credentialId = assertion.id
  }
  if (!prfOutput) {
    throw new Error(
      "This passkey doesn't support PRF, or your browser didn't return " +
        'a PRF output. Try a different passkey or use your recovery words.',
    )
  }

  // Match tapped credential to a slot.
  const slot = slots.find(s => s.credentialId === credentialId)
  if (!slot) {
    throw new Error(
      'The passkey you tapped has no recovery slot. Use a different ' +
        'passkey or use your recovery words.',
    )
  }

  const serverSigningPubKey = importPublicKey(serverIdentity.signingKey)
  // We need the userId to verify and unwrap. The server identity handle
  // embeds it indirectly; we fetch the authenticated user's id via the
  // session endpoint. Reuse the existing auth.sessions/current call —
  // cheapest and already wired.
  const sessionResponse = await api.get<{ user: { id: string } }>(
    'auth/sessions/current',
  )
  const userId = sessionResponse.data.user.id

  const signatureOk = verifyWrappedKmSlot({
    slot,
    userId,
    identitySigningPublicKey: serverSigningPubKey,
  })
  if (!signatureOk) {
    throw new Error(
      'Recovery slot failed signature verification — the server may have ' +
        'tampered with the slot. Refusing to unwrap.',
    )
  }

  const seed = unwrapKmFromSlot({
    slot,
    prfOutput,
    userId,
    verifiedSignature: true,
  })

  // Confirm the unwrapped seed actually matches the server's advertised
  // identity before storing — guards against the extremely unlikely case
  // where signature+unwrap both happen to succeed under wrong key.
  const derived = deriveAllKeys(seed)
  if (
    exportPublicKey(derived.signing.publicKey) !== serverIdentity.signingKey
  ) {
    throw new Error(
      'Unwrapped seed does not match server identity. Refusing to store.',
    )
  }

  await storeSeed(seed)

  // Best-effort: mark the slot as used. Don't block recovery on it.
  api.post(`/users/me/wrapped-keys/${slot.credentialId}/used`).catch(() => {})

  return seed
}
