/**
 * Federation canonical message builder (v2)
 *
 * Produces deterministic string representations of federation messages and
 * server-to-server request envelopes for signing and verification. Covers
 * nonce, timestamp, and protocol_version so those fields are integrity-
 * protected against tampering.
 */

import { sha256 } from '@noble/hashes/sha2.js'
import { bytesToBase64 } from '../encoding/base64'
import { canonicalJson } from './canonical-json'

export interface ServerWrapperSignable {
  method: string
  path: string
  body_hash: string
  nonce: string
  timestamp: string
  peer_server_id: string
  sender_server_id: string
  protocol_version: number
}

/**
 * Canonical string for the server-level (S2S) request signature.
 * Binds the server signature to the exact HTTP request line it authenticates.
 */
export function buildServerSignableWrapper(w: ServerWrapperSignable): string {
  return canonicalJson({
    method: w.method.toUpperCase(),
    path: w.path,
    body_hash: w.body_hash,
    nonce: w.nonce,
    timestamp: w.timestamp,
    peer_server_id: w.peer_server_id,
    sender_server_id: w.sender_server_id,
    protocol_version: w.protocol_version,
  })
}

export function hashBody(body: string): string {
  return bytesToBase64(sha256(new TextEncoder().encode(body)))
}

export function generateNonce(): string {
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  return bytesToBase64(bytes)
}

export function nowIso(): string {
  return new Date().toISOString()
}

/**
 * Validate a timestamp string: must parse, and must be within skewSeconds of now.
 */
export function isTimestampFresh(
  timestamp: string,
  skewSeconds = 300,
): boolean {
  const t = Date.parse(timestamp)
  if (Number.isNaN(t)) return false
  const diff = Math.abs(Date.now() - t) / 1000
  return diff <= skewSeconds
}
