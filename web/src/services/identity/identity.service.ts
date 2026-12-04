/**
 * Identity Service
 * 
 * Manages the federation identity lifecycle:
 * - First-time setup (generate seed, derive keys, register with server)
 * - Recovery words display and copy
 * - Import recovery words on new device
 * - Get current identity for signing requests
 */

import { api } from '@/lib/api'
import {
  generateSeed,
  deriveAllKeys,
  exportPublicKey,
  type DerivedKeys,
} from '@/lib/identity/key-derivation'
import {
  sign,
  generateNonce,
} from '@/lib/identity/signing'
import { buildClientSignableV2 } from '@server/lib/federation/canonical-json'
import {
  parseRecoveryWords,
  RecoveryWordsError,
  seedToRecoveryWords,
  type RecoveryWordsProblem,
} from '@/lib/identity/recovery-words'
import {
  storeSeed,
  getSeed,
  hasIdentity,
  clearIdentity,
} from '@/lib/identity/key-storage'
import { apiErrorMessage } from '@/lib/network-errors'

export interface Identity {
  handle: string | null
  signingKey: string | null
  encryptionKey: string | null
  domain: string
}

/**
 * Check if the user has a local identity (seed stored)
 */
export async function checkHasLocalIdentity(): Promise<boolean> {
  return hasIdentity()
}

/** Throws when the server can't be reached, so a failed request is never read as "no identity". */
export async function fetchIdentityFromServer(): Promise<Identity> {
  const response = await api.get<Identity>('/users/me/identity')
  return response.data
}

/**
 * Generate a new identity (seed and derived keys)
 * Does NOT register with server yet - user must confirm recovery words first
 */
export async function generateNewIdentity(): Promise<{
  seed: Uint8Array
  keys: DerivedKeys
  recoveryWords: string[]
}> {
  const seed = generateSeed()
  const keys = deriveAllKeys(seed)

  return { seed, keys, recoveryWords: seedToRecoveryWords(seed) }
}

/**
 * Complete identity setup after user confirms the recovery words
 * Stores seed locally and registers public keys with server
 */
export async function completeIdentitySetup(
  seed: Uint8Array,
  keys: DerivedKeys,
): Promise<void> {
  try {
    await api.put('/users/me/keys', {
      signingKey: exportPublicKey(keys.signing.publicKey),
      encryptionKey: exportPublicKey(keys.encryption.publicKey),
    })
  } catch (err) {
    if ((err as { response?: { status?: number } })?.response?.status === 409) {
      throw new Error(
        'Your account already has keys. Restore them with your recovery words or a passkey instead.',
      )
    }
    throw err
  }
  await storeSeed(seed)
}

export type RecoveryImportProblem = RecoveryWordsProblem | 'mismatch'

export interface RecoveryImportResult {
  success: boolean
  error?: string
  problem?: RecoveryImportProblem
  /** The word that isn't a recovery word, when `problem` is `unknown-word`. */
  word?: string
}

/**
 * Import identity from the 24 recovery words.
 * Used when logging in on a new device
 */
export async function importIdentityFromRecoveryWords(
  recoveryWords: string,
): Promise<RecoveryImportResult> {
  try {
    const seed = parseRecoveryWords(recoveryWords)
    const keys = deriveAllKeys(seed)
    
    // Get server identity to verify
    const serverIdentity = await fetchIdentityFromServer()
    
    if (serverIdentity?.signingKey) {
      // Verify the imported key matches server
      const derivedSigningKey = exportPublicKey(keys.signing.publicKey)
      if (derivedSigningKey !== serverIdentity.signingKey) {
        return {
          success: false,
          problem: 'mismatch',
          error: 'Recovery words do not match your account',
        }
      }
    }
    
    // Store the seed
    await storeSeed(seed)
    
    // If server doesn't have keys yet, register them
    if (!serverIdentity?.signingKey) {
      await api.put('/users/me/keys', {
        signingKey: exportPublicKey(keys.signing.publicKey),
        encryptionKey: exportPublicKey(keys.encryption.publicKey),
      })
    }
    
    return { success: true }
  } catch (error) {
    return {
      success: false,
      ...(error instanceof RecoveryWordsError && { problem: error.problem, word: error.word }),
      error: error instanceof Error ? error.message : 'Invalid recovery words',
    }
  }
}

/**
 * Get the current local identity with keys
 * Returns null if no identity is stored locally
 */
export async function getLocalIdentity(): Promise<DerivedKeys | null> {
  const seed = await getSeed()
  if (!seed) return null
  
  return deriveAllKeys(seed)
}

/** The recovery words for the identity on this device. */
export async function getRecoveryWords(): Promise<string[] | null> {
  const seed = await getSeed()
  return seed ? seedToRecoveryWords(seed) : null
}

export interface SignedFederationEnvelope {
  signature: string
  nonce: string
  timestamp: string
}

/**
 * Sign a v2 federation envelope. The server forwards the nonce and timestamp
 * unchanged, so the recipient verifies exactly what was signed here.
 */
export async function signFederationEnvelope(
  messageType: string,
  from: string,
  to: string,
  payload: Record<string, unknown> = {},
): Promise<SignedFederationEnvelope> {
  const keys = await getLocalIdentity()
  if (!keys) {
    throw new Error('No identity found. Please set up your federation identity.')
  }

  const nonce = generateNonce()
  const timestamp = new Date().toISOString()
  const message = buildClientSignableV2({
    protocol_version: 2,
    message_type: messageType,
    message_version: 1,
    from,
    to,
    nonce,
    timestamp,
    payload,
  })
  return { signature: await sign(message, keys.signing.privateKey), nonce, timestamp }
}

export async function fetchKmVersion(): Promise<number> {
  const response = await api.get<{ kmVersion: number }>('/users/me/km-version')
  return response.data.kmVersion
}

/**
 * Update the user's alias
 */
export async function updateAlias(alias: string): Promise<{
  success: boolean
  handle?: string
  error?: string
}> {
  try {
    const response = await api.patch<{ alias: string; handle: string }>(
      '/users/me/alias',
      { alias },
    )
    return {
      success: true,
      handle: response.data.handle,
    }
  } catch (error) {
    return {
      success: false,
      error: apiErrorMessage(error, 'Failed to update alias'),
    }
  }
}

/**
 * Clear local identity (for logout or reset)
 */
export async function clearLocalIdentity(): Promise<void> {
  await clearIdentity()
}


/**
 * Reconcile local seed-derived public keys with what the server has
 * published for this user. Three possible outcomes:
 *
 *   - `matched`: local and server keys agree. No action.
 *   - `registered`: the server had NO keys (fresh account, first-time
 *     setup). We registered ours.
 *   - `stale`: the server has DIFFERENT keys than our local seed
 *     derives. Almost always means keys were rotated from another
 *     device. We must NOT PUT our local keys back — that would
 *     overwrite the post-rotation keys and strand the other device's
 *     re-encrypted data. Caller surfaces this so the user can tap a
 *     passkey to unwrap the new seed on this device via
 *     `unlockWithPasskey`.
 */
export type VerifyKeysOutcome = 'matched' | 'registered' | 'stale' | 'unknown'

export async function verifyAndSyncKeys(): Promise<VerifyKeysOutcome> {
  const localKeys = await getLocalIdentity()
  if (!localKeys) return 'unknown'

  let serverIdentity: Identity
  try {
    serverIdentity = await fetchIdentityFromServer()
  } catch {
    return 'unknown'
  }

  const localSigningKey = exportPublicKey(localKeys.signing.publicKey)
  const localEncryptionKey = exportPublicKey(localKeys.encryption.publicKey)

  const signingMatch = localSigningKey === serverIdentity.signingKey
  const encryptionMatch = localEncryptionKey === serverIdentity.encryptionKey

  if (signingMatch && encryptionMatch) return 'matched'

  // Server has NO keys yet → first-time setup for this account.
  // Registering ours is safe because there's nothing to overwrite.
  if (!serverIdentity.signingKey || !serverIdentity.encryptionKey) {
    try {
      await api.put('/users/me/keys', {
        signingKey: localSigningKey,
        encryptionKey: localEncryptionKey,
      })
      return 'registered'
    } catch (error) {
      console.error('Failed to register keys:', error)
      return 'unknown'
    }
  }

  // Server has DIFFERENT keys → rotation happened elsewhere. NEVER
  // PUT our local keys here; doing so would undo the rotation and
  // break the other device's newly re-encrypted data. Flag stale.
  return 'stale'
}
