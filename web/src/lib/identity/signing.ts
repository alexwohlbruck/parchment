import { ed } from '@/lib/identity/ed25519'
import { base64ToBytes, bytesToBase64 } from '@/lib/identity/base64'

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
 * Build a canonical message string for signing (v1, legacy).
 * Retained for message types that have not yet been migrated to v2.
 * New code should use buildSignableMessageV2.
 */
export function buildSignableMessage(
  type: string,
  payload: Record<string, unknown>,
): string {
  const sortedPayload = sortObjectKeys(payload) as Record<string, unknown>
  return JSON.stringify({
    type,
    ...sortedPayload,
  })
}

/**
 * v2 federation envelope: covers nonce, timestamp, and protocol_version so a
 * signature binds the complete message intent. The server recomputes this
 * string and verifies against the same Ed25519 signature.
 */
export interface SignableEnvelopeV2 {
  protocol_version: number
  message_type: string
  message_version: number
  from: string
  to: string
  nonce: string
  timestamp: string
  payload: Record<string, unknown>
}

export function buildSignableMessageV2(env: SignableEnvelopeV2): string {
  return JSON.stringify(
    sortObjectKeys({
      protocol_version: env.protocol_version,
      message_type: env.message_type,
      message_version: env.message_version,
      from: env.from,
      to: env.to,
      nonce: env.nonce,
      timestamp: env.timestamp,
      payload: env.payload,
    }),
  )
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

function sortObjectKeys(obj: unknown): unknown {
  if (typeof obj !== 'object' || obj === null) return obj
  if (Array.isArray(obj)) return obj.map(sortObjectKeys)

  return Object.keys(obj as Record<string, unknown>)
    .sort()
    .reduce((sorted: Record<string, unknown>, key) => {
      sorted[key] = sortObjectKeys((obj as Record<string, unknown>)[key])
      return sorted
    }, {})
}
