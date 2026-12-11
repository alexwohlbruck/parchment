/**
 * Identity-seed storage in localStorage. The seed bytes are never written
 * in the clear: they are wrapped as a v2 envelope under a key derived (HKDF
 * `parchment-seed-wrap-v1`) from a server-held per-device secret that
 * rotates when the user signs out of all devices.
 */

import { useStorage } from '@vueuse/core'
import { hkdf } from '@noble/hashes/hkdf.js'
import { sha256 } from '@noble/hashes/sha2.js'
import { api } from '@/lib/api'
import {
  encryptEnvelopeBytes,
  decryptEnvelopeBytes,
  type AAD,
} from './crypto-envelope'
import { base64ToBytes, bytesToBase64 } from './base64'
import { getOrCreateDeviceId } from './device-id'

const SEED_KEY = 'parchment-identity-seed'
const WRAP_KEY_CONTEXT = 'parchment-seed-wrap-v1'

let seedStorage: ReturnType<typeof useStorage<string | null>> | null = null
function getSeedStorage() {
  if (!seedStorage) seedStorage = useStorage<string | null>(SEED_KEY, null)
  return seedStorage
}

class WrapSecretUnavailableError extends Error {
  readonly reason: unknown
  constructor(reason: unknown) {
    super('device wrap secret unavailable')
    this.name = 'WrapSecretUnavailableError'
    this.reason = reason
  }
}

class WrapSecretRotatedError extends Error {
  constructor() {
    super('device wrap secret has been rotated; cached envelope unreadable')
    this.name = 'WrapSecretRotatedError'
  }
}

let cachedWrapKey: { deviceId: string; key: Uint8Array } | null = null

async function fetchWrapSecret(deviceId: string): Promise<Uint8Array> {
  try {
    const response = await api.get<{ secret: string }>(
      `users/me/devices/${deviceId}/wrap-secret`,
    )
    return base64ToBytes(response.data.secret)
  } catch (err) {
    throw new WrapSecretUnavailableError(err)
  }
}

async function deriveWrapKey(): Promise<Uint8Array> {
  const deviceId = getOrCreateDeviceId()
  if (cachedWrapKey && cachedWrapKey.deviceId === deviceId) {
    return cachedWrapKey.key
  }
  const secret = await fetchWrapSecret(deviceId)
  const key = hkdf(
    sha256,
    secret,
    undefined,
    new TextEncoder().encode(WRAP_KEY_CONTEXT),
    32,
  )
  cachedWrapKey = { deviceId, key }
  return key
}

function buildWrapAad(): AAD {
  return {
    userId: getOrCreateDeviceId(),
    recordType: 'seed-wrap',
    recordId: 'local',
    keyContext: WRAP_KEY_CONTEXT,
  }
}

async function wrapSeed(seed: Uint8Array): Promise<Uint8Array> {
  const key = await deriveWrapKey()
  return encryptEnvelopeBytes({ plaintext: seed, key, aad: buildWrapAad() })
}

async function unwrapSeed(envelopeBytes: Uint8Array): Promise<Uint8Array> {
  const key = await deriveWrapKey()
  try {
    return decryptEnvelopeBytes({
      envelope: envelopeBytes,
      key,
      aad: buildWrapAad(),
    })
  } catch {
    // AEAD fail — secret was rotated (or envelope is corrupt). Drop the
    // cached key so the next call refetches cleanly.
    cachedWrapKey = null
    throw new WrapSecretRotatedError()
  }
}

export async function storeSeed(seed: Uint8Array): Promise<void> {
  const envelope = await wrapSeed(seed)
  getSeedStorage().value = bytesToBase64(envelope)
}

export async function getSeed(): Promise<Uint8Array | null> {
  const stored = getSeedStorage().value
  if (!stored) return null

  try {
    // Only v2 envelopes are accepted: a plain 32-byte blob planted by XSS
    // must never round-trip as the user's seed.
    const bytes = base64ToBytes(stored)

    try {
      const unwrapped = await unwrapSeed(bytes)
      if (unwrapped.length !== 32) return null
      return unwrapped
    } catch (err) {
      // A rotated secret makes the envelope permanently unreadable, so clear
      // it; an unavailable secret (offline, 401) keeps it for a later retry.
      if (err instanceof WrapSecretRotatedError) await clearIdentity()
      return null
    }
  } catch (err) {
    console.warn('[key-storage] getSeed failed unexpectedly', err)
    return null
  }
}

export async function hasIdentity(): Promise<boolean> {
  const seed = await getSeed()
  return seed !== null
}

export async function clearIdentity(): Promise<void> {
  getSeedStorage().value = null
}
