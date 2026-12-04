import { ed } from '@/lib/identity/ed25519'
import { base64ToBytes, bytesToBase64 } from '@/lib/identity/base64'
import {
  canonicalize,
  NonCanonicalJsonError,
} from '@server/lib/federation/canonical-json'

/**
 * Sign a message with an Ed25519 private key
 * @param message - Message string to sign
 * @param privateKey - Ed25519 private key (32 bytes)
 * @returns Base64-encoded signature
 */
export async function sign(
  message: string,
  privateKey: Uint8Array,
): Promise<string> {
  const messageBytes = new TextEncoder().encode(message)
  const signature = await ed.signAsync(messageBytes, privateKey)
  return bytesToBase64(signature)
}

/**
 * Verify an Ed25519 signature
 * @param message - Original message
 * @param signature - Base64-encoded signature
 * @param publicKey - Ed25519 public key
 * @returns true if valid
 */
export function verify(
  message: string,
  signature: string,
  publicKey: Uint8Array,
): boolean {
  try {
    const messageBytes = new TextEncoder().encode(message)
    const signatureBytes = base64ToBytes(signature)
    return ed.verify(signatureBytes, messageBytes, publicKey)
  } catch {
    return false
  }
}

/**
 * v1 signable string: `{"type":<type>` then the payload's canonical members.
 * Only signs local records; federation messages use `buildClientSignableV2`.
 */
export function buildSignableMessage(
  type: string,
  payload: Record<string, unknown>,
): string {
  if ('type' in payload) {
    throw new NonCanonicalJsonError('A v1 payload cannot have a type key')
  }
  return JSON.stringify({
    type,
    ...(canonicalize(payload) as Record<string, unknown>),
  })
}

/**
 * Generate a 16-byte random nonce, base64-encoded. Used by the v2 envelope.
 */
export function generateNonce(): string {
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  return bytesToBase64(bytes)
}

/**
 * Lexicographic byte comparison — shorter prefix wins ties. Used to produce a
 * canonical ordering when two parties must agree on input ordering to derive
 * the same symmetric value (SAS digits, safety numbers). Not constant-time;
 * inputs are public keys, not secrets.
 */
export function compareBytes(a: Uint8Array, b: Uint8Array): number {
  const len = Math.min(a.length, b.length)
  for (let i = 0; i < len; i++) {
    if (a[i] !== b[i]) return a[i] - b[i]
  }
  return a.length - b.length
}
