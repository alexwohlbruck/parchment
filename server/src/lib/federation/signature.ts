import * as ed from '@noble/ed25519'
import { base64ToBytes, bytesToBase64 } from '../encoding/base64'

// Use the synchronous sha512 from @noble/hashes
// For Bun/Node.js environments, we need to set up the sha512 function
import { sha512 } from '@noble/hashes/sha2.js'
ed.hashes.sha512 = (...m) => sha512(ed.etc.concatBytes(...m))

/**
 * Malformed input to verifySignature — distinct from a well-formed but invalid
 * signature, which returns false.
 */
export class MalformedSignatureInputError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'MalformedSignatureInputError'
  }
}

/**
 * Verify an Ed25519 signature.
 * - Returns true / false for a well-formed signature that verifies / doesn't verify.
 * - Throws MalformedSignatureInputError if inputs can't be decoded. Callers should
 *   treat this as a 4xx (sender sent garbage) rather than a 500.
 */
export function verifySignature(
  message: string,
  signature: string,
  publicKey: string,
): boolean {
  let signatureBytes: Uint8Array
  let publicKeyBytes: Uint8Array
  try {
    signatureBytes = base64ToBytes(signature)
    publicKeyBytes = base64ToBytes(publicKey)
  } catch (err) {
    throw new MalformedSignatureInputError(
      `Invalid base64 in signature or public key: ${(err as Error).message}`,
    )
  }

  if (signatureBytes.length !== 64) {
    throw new MalformedSignatureInputError(
      `Signature must be 64 bytes, got ${signatureBytes.length}`,
    )
  }
  if (publicKeyBytes.length !== 32) {
    throw new MalformedSignatureInputError(
      `Public key must be 32 bytes, got ${publicKeyBytes.length}`,
    )
  }

  const messageBytes = new TextEncoder().encode(message)
  return ed.verify(signatureBytes, messageBytes, publicKeyBytes)
}

/**
 * Sign a message with an Ed25519 private key (for testing/internal use)
 * In production, signing should happen client-side
 * @param message - The message to sign
 * @param privateKey - Base64-encoded Ed25519 private key (seed)
 * @returns Base64-encoded signature
 */
export async function signMessage(
  message: string,
  privateKey: string,
): Promise<string> {
  const messageBytes = new TextEncoder().encode(message)
  const privateKeyBytes = base64ToBytes(privateKey)
  const signature = await ed.signAsync(messageBytes, privateKeyBytes)
  return bytesToBase64(signature)
}

/**
 * Build a canonical message string for signing federation messages
 * This ensures consistent message format across servers
 * @param type - Message type (e.g., 'FRIEND_INVITE', 'FRIEND_ACCEPT')
 * @param payload - Message payload object
 * @returns Canonical string representation for signing
 */
export function buildSignableMessage(type: string, payload: object): string {
  // Sort keys and stringify for consistent ordering
  const sortedPayload = sortObjectKeys(payload)
  return JSON.stringify({
    type,
    ...sortedPayload,
  })
}

/**
 * Get the public key from a private key (seed)
 * @param privateKey - Base64-encoded Ed25519 private key (32-byte seed)
 * @returns Base64-encoded public key
 */
export async function getPublicKeyFromPrivate(privateKey: string): Promise<string> {
  const privateKeyBytes = base64ToBytes(privateKey)
  const publicKeyBytes = await ed.getPublicKeyAsync(privateKeyBytes)
  return bytesToBase64(publicKeyBytes)
}

function sortObjectKeys(obj: object): object {
  if (typeof obj !== 'object' || obj === null) return obj
  if (Array.isArray(obj)) return obj.map(sortObjectKeys)
  
  return Object.keys(obj)
    .sort()
    .reduce((sorted: Record<string, unknown>, key) => {
      sorted[key] = sortObjectKeys((obj as Record<string, unknown>)[key] as object)
      return sorted
    }, {})
}
