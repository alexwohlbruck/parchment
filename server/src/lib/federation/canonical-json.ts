/**
 * Canonical JSON for everything Parchment signs or hashes: RFC 8785 (JCS).
 * Shared with the web client, so it must stay dependency-free.
 */

export class NonCanonicalJsonError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'NonCanonicalJsonError'
  }
}

// JS objects list integer-like keys first in numeric order, which JCS doesn't.
const INTEGER_LIKE_KEY = /^(0|[1-9]\d*)$/
const LONE_SURROGATE = /[\uD800-\uDFFF]/u

function checkString(value: string, path: string): void {
  if (LONE_SURROGATE.test(value)) {
    throw new NonCanonicalJsonError(`${path} has a lone surrogate`)
  }
}

/**
 * A copy of `value` with object keys sorted by UTF-16 code units, which
 * `JSON.stringify` then serializes exactly as JCS does. Throws on input
 * where the two would differ. Members whose value is `undefined` are omitted.
 */
export function canonicalize(value: unknown, path = '$'): unknown {
  if (typeof value === 'string') {
    checkString(value, path)
    return value
  }
  if (typeof value === 'number') {
    if (!Number.isFinite(value)) {
      throw new NonCanonicalJsonError(`${path} is not a finite number`)
    }
    return value
  }
  if (typeof value !== 'object' || value === null) return value
  if (Array.isArray(value)) {
    return value.map((item, i) => canonicalize(item, `${path}[${i}]`))
  }

  const record = value as Record<string, unknown>
  const sorted: Record<string, unknown> = {}
  for (const key of Object.keys(record).sort()) {
    const keyPath = `${path}.${key}`
    if (INTEGER_LIKE_KEY.test(key)) {
      throw new NonCanonicalJsonError(`${keyPath} is an integer-like key`)
    }
    checkString(key, keyPath)
    sorted[key] = canonicalize(record[key], keyPath)
  }
  return sorted
}

export function canonicalJson(value: unknown): string {
  return JSON.stringify(canonicalize(value))
}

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

/**
 * Canonical string for the client-level federation message signature (v2).
 * Covers every field a recipient needs to trust before it executes the message.
 */
export function buildClientSignableV2(env: SignableEnvelopeV2): string {
  return canonicalJson({
    protocol_version: env.protocol_version,
    message_type: env.message_type,
    message_version: env.message_version,
    from: env.from,
    to: env.to,
    nonce: env.nonce,
    timestamp: env.timestamp,
    payload: env.payload,
  })
}
