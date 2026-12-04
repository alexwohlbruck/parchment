import { describe, test, expect, beforeAll } from 'vitest'
import {
  generateSeed,
  deriveSigningKeyPair,
  type KeyPair,
} from './key-derivation'
import { sign, verify, buildSignableMessage } from './signing'

describe('Ed25519 Signing and Verification', () => {
  let keyPair: KeyPair

  beforeAll(() => {
    const seed = generateSeed()
    keyPair = deriveSigningKeyPair(seed)
  })

  test('signs and verifies message', async () => {
    const message = 'Hello, world!'
    const signature = await sign(message, keyPair.privateKey)

    expect(typeof signature).toBe('string')
    expect(signature.length).toBeGreaterThan(0)

    const isValid = verify(message, signature, keyPair.publicKey)
    expect(isValid).toBe(true)
  })

  test('verification fails with wrong message', async () => {
    const message = 'Original message'
    const signature = await sign(message, keyPair.privateKey)

    const isValid = verify('Different message', signature, keyPair.publicKey)
    expect(isValid).toBe(false)
  })

  test('verification fails with wrong public key', async () => {
    const message = 'Test message'
    const signature = await sign(message, keyPair.privateKey)

    const differentSeed = generateSeed()
    const differentKeyPair = deriveSigningKeyPair(differentSeed)

    const isValid = verify(message, signature, differentKeyPair.publicKey)
    expect(isValid).toBe(false)
  })

  test('verification fails with corrupted signature', async () => {
    const message = 'Test message'
    const signature = await sign(message, keyPair.privateKey)

    // Corrupt the signature
    const corruptedSignature = signature.slice(0, -2) + 'XX'

    const isValid = verify(message, corruptedSignature, keyPair.publicKey)
    expect(isValid).toBe(false)
  })
})

describe('Signable Message Building', () => {
  test('builds message with sorted keys', () => {
    const payload = { zebra: 'last', alpha: 'first', beta: 'middle' }
    const message = buildSignableMessage('TEST', payload)
    const parsed = JSON.parse(message)

    expect(parsed.type).toBe('TEST')
    expect(parsed.alpha).toBe('first')
    expect(parsed.beta).toBe('middle')
    expect(parsed.zebra).toBe('last')

    // Verify keys are present in the stringified message
    expect(message).toContain('"alpha"')
    expect(message).toContain('"type"')
  })

  test('produces consistent output regardless of input order', () => {
    const message1 = buildSignableMessage('TEST', { b: 2, a: 1 })
    const message2 = buildSignableMessage('TEST', { a: 1, b: 2 })
    expect(message1).toBe(message2)
  })

  test('rejects a payload type key', () => {
    expect(() => buildSignableMessage('TEST', { type: 'other' })).toThrow()
  })

  test('rejects integer-like keys', () => {
    expect(() => buildSignableMessage('TEST', { 9: 'a' })).toThrow()
  })
})
