/** The client's known-answer vectors, checked against the server's side of the same formats. */
import { describe, expect, test } from 'bun:test'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import {
  buildClientSignableV2,
  canonicalJson,
  NonCanonicalJsonError,
  type SignableEnvelopeV2,
} from './canonical-json'
import { verifySignature } from './signature'
import { derivePrfSalt } from '../auth/passkey-prf'
import { validateV2EnvelopeShape } from '../crypto-envelope'
import { base64ToBytes, bytesToBase64 } from '../encoding/base64'

interface Vector {
  name: string
  kind: string
  input: Record<string, any>
  expected: Record<string, any>
}

const { vectors } = JSON.parse(
  readFileSync(
    resolve(import.meta.dir, '../../../../web/src/test/fixtures/identity/vectors.json'),
    'utf8',
  ),
) as { vectors: Vector[] }

const ofKind = (kind: string) => vectors.filter((v) => v.kind === kind)
const one = (kind: string) => {
  const [vector] = ofKind(kind)
  if (!vector) throw new Error(`no ${kind} vector`)
  return vector
}
const hex = (bytes: Uint8Array) =>
  Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
const unhex = (s: string) =>
  new Uint8Array((s.match(/.{2}/g) ?? []).map((b) => parseInt(b, 16)))
const signingKeyOf = (seed: string) =>
  ofKind('seed-keys').find((v) => v.input.seed === seed)!.expected.signingPublicKey

describe('client identity vectors on the server', () => {
  test.each(ofKind('base64').map((v) => [v.name, v] as const))('%s', (_name, v) => {
    expect(bytesToBase64(unhex(v.input.bytes))).toBe(v.expected.base64)
    expect(hex(base64ToBytes(v.expected.base64))).toBe(v.input.bytes)
  })

  test.each(ofKind('canonical-json').map((v) => [v.name, v] as const))('%s', (_name, v) => {
    if (v.expected.error) {
      expect(() => canonicalJson(v.input.value)).toThrow(NonCanonicalJsonError)
    } else {
      expect(canonicalJson(v.input.value)).toBe(v.expected.json)
    }
  })

  test('builds the same v2 federation string and accepts its signature', () => {
    const v = one('signable-v2')
    const message = buildClientSignableV2(v.input.envelope as SignableEnvelopeV2)
    expect(message).toBe(v.expected.message)
    expect(verifySignature(message, v.expected.signature, signingKeyOf(v.input.seed))).toBe(true)
  })

  test('accepts the v1 signable signature', () => {
    const v = one('signable-v1')
    expect(
      verifySignature(v.expected.message, v.expected.signature, signingKeyOf(v.input.seed)),
    ).toBe(true)
  })

  test('rejects a signature over a different message', () => {
    const v = one('signable-v2')
    expect(
      verifySignature(v.expected.message + ' ', v.expected.signature, signingKeyOf(v.input.seed)),
    ).toBe(false)
  })

  test('derives the same passkey PRF salt', () => {
    expect(hex(derivePrfSalt())).toBe(one('prf-salt').expected.salt)
  })

  test('accepts every client v2 envelope as well formed', () => {
    const envelopes = vectors.flatMap((v) =>
      [v.expected.envelope, v.expected.encryptedData, v.expected.slot?.wrappedKm, v.expected.payload?.sealedSeed]
        .filter((e): e is string => typeof e === 'string' && v.kind !== 'collection-share'),
    )
    expect(envelopes.length).toBeGreaterThan(10)
    for (const envelope of envelopes) {
      expect(validateV2EnvelopeShape(envelope)).toEqual({ valid: true })
    }
  })
})
