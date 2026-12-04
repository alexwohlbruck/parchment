import { describe, test, expect, beforeAll } from 'vitest'
import {
  generateSeed,
  deriveSigningKeyPair,
  deriveEncryptionKeyPair,
  deriveAllKeys,
  exportPublicKey,
  importPublicKey,
} from './key-derivation'

describe('Seed Generation', () => {
  test('generates 32-byte seed', () => {
    const seed = generateSeed()
    expect(seed).toBeInstanceOf(Uint8Array)
    expect(seed.length).toBe(32)
  })

  test('generates unique seeds', () => {
    const seed1 = generateSeed()
    const seed2 = generateSeed()
    expect(seed1).not.toEqual(seed2)
  })

  test('seed has good entropy (not all zeros or ones)', () => {
    const seed = generateSeed()
    const uniqueBytes = new Set(seed)
    // A random 32-byte seed should have many unique byte values
    expect(uniqueBytes.size).toBeGreaterThan(10)
  })
})

describe('Key Derivation', () => {
  let seed: Uint8Array

  beforeAll(() => {
    seed = generateSeed()
  })

  test('derives signing keypair from seed', () => {
    const keyPair = deriveSigningKeyPair(seed)
    expect(keyPair.privateKey).toBeInstanceOf(Uint8Array)
    expect(keyPair.publicKey).toBeInstanceOf(Uint8Array)
    expect(keyPair.privateKey.length).toBe(32)
    expect(keyPair.publicKey.length).toBe(32)
  })

  test('derives encryption keypair from seed', () => {
    const keyPair = deriveEncryptionKeyPair(seed)
    expect(keyPair.privateKey).toBeInstanceOf(Uint8Array)
    expect(keyPair.publicKey).toBeInstanceOf(Uint8Array)
    expect(keyPair.privateKey.length).toBe(32)
    expect(keyPair.publicKey.length).toBe(32)
  })

  test('signing and encryption keys are different', () => {
    const signing = deriveSigningKeyPair(seed)
    const encryption = deriveEncryptionKeyPair(seed)
    expect(signing.privateKey).not.toEqual(encryption.privateKey)
    expect(signing.publicKey).not.toEqual(encryption.publicKey)
  })

  test('deriveAllKeys returns both keypairs', () => {
    const keys = deriveAllKeys(seed)
    expect(keys.signing).toBeDefined()
    expect(keys.encryption).toBeDefined()
    expect(keys.signing.privateKey.length).toBe(32)
    expect(keys.encryption.privateKey.length).toBe(32)
  })

  test('same seed produces same keys', () => {
    const keys1 = deriveAllKeys(seed)
    const keys2 = deriveAllKeys(seed)
    expect(keys1.signing.privateKey).toEqual(keys2.signing.privateKey)
    expect(keys1.signing.publicKey).toEqual(keys2.signing.publicKey)
    expect(keys1.encryption.privateKey).toEqual(keys2.encryption.privateKey)
    expect(keys1.encryption.publicKey).toEqual(keys2.encryption.publicKey)
  })

  test('different seeds produce different keys', () => {
    const otherSeed = generateSeed()
    const keys1 = deriveAllKeys(seed)
    const keys2 = deriveAllKeys(otherSeed)
    expect(keys1.signing.privateKey).not.toEqual(keys2.signing.privateKey)
    expect(keys1.encryption.privateKey).not.toEqual(keys2.encryption.privateKey)
  })
})

describe('Public Key Export/Import', () => {
  test('exports and imports public key correctly', () => {
    const seed = generateSeed()
    const keyPair = deriveSigningKeyPair(seed)

    const exported = exportPublicKey(keyPair.publicKey)
    expect(typeof exported).toBe('string')

    const imported = importPublicKey(exported)
    expect(imported).toEqual(keyPair.publicKey)
  })
})
