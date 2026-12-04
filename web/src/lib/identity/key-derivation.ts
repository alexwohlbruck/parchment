import { ed } from '@/lib/identity/ed25519'
import { x25519 } from '@noble/curves/ed25519.js'
import { sha256 } from '@noble/hashes/sha2.js'
import { hkdf } from '@noble/hashes/hkdf.js'
import { base64ToBytes, bytesToBase64 } from '@/lib/identity/base64'

export interface KeyPair {
  publicKey: Uint8Array
  privateKey: Uint8Array
}

export interface DerivedKeys {
  signing: KeyPair
  encryption: KeyPair
}

/**
 * Generate a cryptographically secure 32-byte seed
 * The recovery words encode this seed
 */
export function generateSeed(): Uint8Array {
  return crypto.getRandomValues(new Uint8Array(32))
}

/**
 * Derive an Ed25519 signing keypair from a seed
 * @param seed - 32-byte seed
 * @returns Ed25519 keypair
 */
export function deriveSigningKeyPair(seed: Uint8Array): KeyPair {
  // Use HKDF to derive signing key material from seed
  const signingMaterial = hkdf(
    sha256,
    seed,
    undefined,
    new TextEncoder().encode('parchment-signing-v1'),
    32,
  )
  const publicKey = ed.getPublicKey(signingMaterial)

  return {
    privateKey: signingMaterial,
    publicKey,
  }
}

/**
 * Derive an X25519 encryption keypair from a seed
 * @param seed - 32-byte seed
 * @returns X25519 keypair
 */
export function deriveEncryptionKeyPair(seed: Uint8Array): KeyPair {
  // Use HKDF to derive encryption key material from seed
  // Use different info string to get different key
  const encryptionMaterial = hkdf(
    sha256,
    seed,
    undefined,
    new TextEncoder().encode('parchment-encryption-v1'),
    32,
  )
  const publicKey = x25519.getPublicKey(encryptionMaterial)

  return {
    privateKey: encryptionMaterial,
    publicKey,
  }
}

/**
 * Derive both signing and encryption keypairs from a single seed
 * @param seed - 32-byte seed
 * @returns Both keypairs
 */
export function deriveAllKeys(seed: Uint8Array): DerivedKeys {
  return {
    signing: deriveSigningKeyPair(seed),
    encryption: deriveEncryptionKeyPair(seed),
  }
}

/**
 * Export a public key as base64 string
 */
export function exportPublicKey(publicKey: Uint8Array): string {
  return bytesToBase64(publicKey)
}

/**
 * Import a public key from base64 string
 */
export function importPublicKey(base64Key: string): Uint8Array {
  return base64ToBytes(base64Key)
}

/**
 * HKDF `info` context for the personal encryption key. Also used as the
 * v2-envelope `keyContext` when building AAD for personal-blob ciphertexts
 * (search history, friend pins, user-e2ee integration configs, etc.).
 * Consumers that craft AAD by hand should import this constant — never
 * hard-code the string — so HKDF and AAD stay in lock-step.
 */
export const PERSONAL_KEY_CONTEXT = 'parchment-personal-v1'

/**
 * Derive a personal encryption key from the user's seed
 * Used for encrypting personal data (saved places, search history, etc.)
 * @param seed - 32-byte user seed
 * @returns 32-byte AES key
 */
export function derivePersonalKey(seed: Uint8Array): Uint8Array {
  return hkdf(
    sha256,
    seed,
    undefined,
    new TextEncoder().encode(PERSONAL_KEY_CONTEXT),
    32,
  )
}

/**
 * Derive the metadata encryption key from the user's seed.
 * Separate HKDF context (parchment-metadata-v1) keeps it domain-separated
 * from the personal key — a misconfiguration that reused one key for
 * both buckets would fail AEAD rather than silently cross-decrypting.
 */
export function deriveMetadataKey(seed: Uint8Array): Uint8Array {
  return hkdf(
    sha256,
    seed,
    undefined,
    new TextEncoder().encode('parchment-metadata-v1'),
    32,
  )
}

/**
 * Derive a collection-specific encryption key
 * Each collection gets a unique key derived from the user's seed + collection ID
 * @param seed - 32-byte user seed
 * @param collectionId - Unique collection identifier
 * @returns 32-byte AES key
 */
export function deriveCollectionKey(
  seed: Uint8Array,
  collectionId: string,
  keyVersion: number = 1,
): Uint8Array {
  // Version 1 keeps the legacy `parchment-collection-${id}` HKDF context for
  // backward compatibility with collections created before key rotation was
  // introduced. Higher versions append `-v${n}` so rotation produces a fresh,
  // independent key that old-revoked share recipients cannot derive.
  const info =
    keyVersion === 1
      ? `parchment-collection-${collectionId}`
      : `parchment-collection-${collectionId}-v${keyVersion}`
  return hkdf(sha256, seed, undefined, new TextEncoder().encode(info), 32)
}
