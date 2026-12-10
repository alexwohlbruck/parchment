/**
 * Known-answer tests: fixed inputs must give byte-identical outputs in every client.
 * Regenerate non-standard vectors with UPDATE_IDENTITY_VECTORS=1 only for a deliberate format change.
 */
import { readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, test, vi } from 'vitest'
import { hkdf } from '@noble/hashes/hkdf.js'
import { sha256 } from '@noble/hashes/sha2.js'
import { x25519 } from '@noble/curves/ed25519.js'
import { ed } from './ed25519'
import { base64ToBytes, bytesToBase64 } from './base64'
import {
  deriveAllKeys,
  deriveCollectionKey,
  deriveMetadataKey,
  derivePersonalKey,
} from './key-derivation'
import {
  decryptAny,
  decryptEnvelopeString,
  encodeAAD,
  encryptEnvelopeString,
  type AAD,
} from './crypto-envelope'
import {
  buildSignableMessage,
  compareBytes,
  sign,
  verify,
} from './signing'
import {
  buildClientSignableV2,
  canonicalJson,
  type SignableEnvelopeV2,
} from '@server/lib/federation/canonical-json'
import { parseRecoveryWords, seedToRecoveryWords } from './recovery-words'
import { decryptMetadataField, encryptMetadataField } from './metadata-crypto'
import {
  buildRelationshipId,
  decrypt,
  decryptForFriendV2,
  decryptFromFriend,
  deriveAesKeyFromSharedSecret,
  deriveSharedSecret,
  encrypt,
  encryptForFriend,
  encryptForFriendV2,
  type FriendShareBinding,
} from './friend-encryption'
import { openCollectionShare, sealCollectionShare } from './collection-share'
import {
  decryptCanvasBody,
  decryptCanvasMetadata,
  decryptCollectionMetadata,
  decryptCollectionPoint,
  decryptRouteBody,
  decryptRouteMetadata,
  decryptTripBody,
  decryptTripMetadata,
  encryptCanvasBody,
  encryptCanvasMetadata,
  encryptCollectionMetadata,
  encryptCollectionPoint,
  encryptRouteBody,
  encryptRouteMetadata,
  encryptTripBody,
  encryptTripMetadata,
  type CollectionPointFields,
} from './library-crypto'
import {
  buildWrappedKmSlot,
  derivePrfSalt,
  deriveWrapKey,
  unwrapKmFromSlot,
  verifyWrappedKmSlot,
} from './passkey-prf'
import { deriveSAS, openTransferredSeed, sealSeedForTransfer } from './device-transfer'
import { deriveSafetyNumber } from './key-pinning'
import { personalBlobAad } from './rotation/rebuild-records'
import {
  decryptDeviceInfo,
  decryptDeviceLocation,
  deriveDeviceKey,
  encryptDeviceInfo,
  encryptDeviceLocation,
} from './device-encryption'
import type { LocationData } from '@/lib/friends/location-data'

vi.mock('./key-storage', () => ({ getSeed: async () => null }))

type Json = Record<string, any>
interface Vector {
  name: string
  kind: string
  standard?: string
  input: Json
  expected: Json
}

const VECTORS_PATH = resolve(process.cwd(), 'src/test/fixtures/identity/vectors.json')
const file = JSON.parse(readFileSync(VECTORS_PATH, 'utf8')) as { vectors: Vector[] }
const UPDATE = process.env.UPDATE_IDENTITY_VECTORS === '1'

const hex = (bytes: Uint8Array) =>
  Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
const unhex = (s: string) =>
  new Uint8Array((s.match(/.{2}/g) ?? []).map((b) => parseInt(b, 16)))
const utf8 = (s: string) => new TextEncoder().encode(s)

/** Feed the next fixed value to each request for random bytes, in order. */
function injectRandom(values: string[] = []) {
  const queue = values.map(unhex)
  vi.spyOn(globalThis.crypto, 'getRandomValues').mockImplementation((target) => {
    const out = target as Uint8Array
    const next = queue.shift()
    if (!next || next.length !== out.length) {
      throw new Error(`vector supplies no ${out.length}-byte random value here`)
    }
    out.set(next)
    return target
  })
}

const sealedKinds = {
  'canvas-metadata': [encryptCanvasMetadata, decryptCanvasMetadata, 'metadata', 'canvasId'],
  'canvas-body': [encryptCanvasBody, decryptCanvasBody, 'body', 'canvasId'],
  'route-metadata': [encryptRouteMetadata, decryptRouteMetadata, 'metadata', 'routeId'],
  'route-body': [encryptRouteBody, decryptRouteBody, 'body', 'routeId'],
  'trip-metadata': [encryptTripMetadata, decryptTripMetadata, 'metadata', 'tripId'],
  'trip-body': [encryptTripBody, decryptTripBody, 'body', 'tripId'],
} as const

const kinds: Record<string, (i: Json) => Json | Promise<Json>> = {
  base64: (i) => {
    const base64 = bytesToBase64(unhex(i.bytes))
    return { base64, decoded: hex(base64ToBytes(base64)) }
  },
  hkdf: (i) => ({
    okm: hex(
      hkdf(sha256, unhex(i.ikm), i.salt ? unhex(i.salt) : undefined, unhex(i.info), i.length),
    ),
  }),
  x25519: (i) => ({
    publicKey: hex(x25519.getPublicKey(unhex(i.privateKey))),
    sharedSecret: hex(deriveSharedSecret(unhex(i.privateKey), unhex(i.peerPublicKey))),
  }),
  ed25519: async (i) => {
    const publicKey = ed.getPublicKey(unhex(i.privateKey))
    const signature = await sign(i.message, unhex(i.privateKey))
    return {
      publicKey: hex(publicKey),
      signature: hex(base64ToBytes(signature)),
      verified: verify(i.message, signature, publicKey),
    }
  },
  'aes-256-gcm': (i) => ({
    plaintext: hex(
      utf8(decrypt(bytesToBase64(unhex(i.ciphertextAndTag)), bytesToBase64(unhex(i.nonce)), unhex(i.key))),
    ),
  }),
  'recovery-words': (i) => {
    const words = seedToRecoveryWords(unhex(i.seed)).join(' ')
    return { words, seed: hex(parseRecoveryWords(words)) }
  },
  'seed-keys': (i) => {
    const seed = unhex(i.seed)
    const keys = deriveAllKeys(seed)
    return {
      signingPrivateKey: hex(keys.signing.privateKey),
      signingPublicKey: bytesToBase64(keys.signing.publicKey),
      encryptionPrivateKey: hex(keys.encryption.privateKey),
      encryptionPublicKey: bytesToBase64(keys.encryption.publicKey),
      personalKey: hex(derivePersonalKey(seed)),
      metadataKey: hex(deriveMetadataKey(seed)),
    }
  },
  'collection-key': (i) => ({
    key: hex(deriveCollectionKey(unhex(i.seed), i.collectionId, i.keyVersion)),
  }),
  'aad-encoding': (i) => ({ bytes: hex(encodeAAD(i.aad as AAD)) }),
  'envelope-v2': (i) => {
    injectRandom(i.random)
    const params = { key: unhex(i.key), aad: i.aad as AAD }
    const envelope = encryptEnvelopeString({ plaintext: i.plaintext, ...params })
    return { envelope, opened: decryptEnvelopeString({ envelope, ...params }) }
  },
  'legacy-v1-blob': (i) => {
    injectRandom(i.random)
    const key = unhex(i.key)
    const blob = encrypt(i.plaintext, key)
    const aad = { userId: '', recordType: '', recordId: '', keyContext: '' }
    return { ...blob, opened: decryptAny({ input: blob, key, aad }) }
  },
  'personal-blob': (i) => {
    injectRandom(i.random)
    const params = {
      key: derivePersonalKey(unhex(i.seed)),
      aad: personalBlobAad(i.userId, i.blobType),
    }
    const envelope = encryptEnvelopeString({ plaintext: JSON.stringify(i.value), ...params })
    return { envelope, opened: JSON.parse(decryptEnvelopeString({ envelope, ...params })) }
  },
  'metadata-field': (i) => {
    injectRandom(i.random)
    const params = { seed: unhex(i.seed), userId: i.userId, fieldName: i.fieldName }
    const envelope = encryptMetadataField({ plaintext: i.plaintext, ...params })
    return { envelope, opened: decryptMetadataField({ envelope, ...params }) }
  },
  'collection-metadata': (i) => {
    injectRandom(i.random)
    const params = {
      source: i.key ? { key: unhex(i.key) } : { seed: unhex(i.seed) },
      userId: i.userId,
      collectionId: i.collectionId,
      keyVersion: i.keyVersion,
    }
    const envelope = encryptCollectionMetadata({ metadata: i.metadata, ...params })
    return { envelope, opened: decryptCollectionMetadata({ envelope, ...params }) }
  },
  'collection-metadata-legacy-context': (i) => {
    injectRandom(i.random)
    const seed = unhex(i.seed)
    const envelope = encryptEnvelopeString({
      plaintext: JSON.stringify(i.metadata),
      key: deriveCollectionKey(seed, i.collectionId, i.keyVersion),
      aad: i.legacyAad as AAD,
    })
    return {
      envelope,
      opened: decryptCollectionMetadata({
        envelope,
        source: { seed },
        userId: i.userId,
        collectionId: i.collectionId,
        keyVersion: i.keyVersion,
      }),
    }
  },
  'collection-point': (i) => {
    injectRandom(i.random)
    const params = {
      source: { seed: unhex(i.seed) },
      ownerUserId: i.ownerUserId,
      collectionId: i.collectionId,
      keyVersion: i.keyVersion,
    }
    const encryptedData = encryptCollectionPoint({
      point: i.point as CollectionPointFields,
      pointId: i.pointId,
      ...params,
    })
    return {
      encryptedData,
      opened: decryptCollectionPoint({ point: { id: i.pointId, encryptedData }, ...params }),
    }
  },
  'sealed-record': (i) => {
    injectRandom(i.random)
    const [seal, open, valueField, idField] = sealedKinds[i.record as keyof typeof sealedKinds]
    const params = { seed: unhex(i.seed), userId: i.userId, [idField]: i.id }
    const envelope = (seal as (p: Json) => string)({ ...params, [valueField]: i.value })
    return { envelope, opened: (open as (p: Json) => unknown)({ ...params, envelope }) }
  },
  'device-record': (i) => {
    injectRandom(i.random)
    const params = { seed: unhex(i.seed), userId: i.userId, deviceId: i.deviceId }
    const key = hex(deriveDeviceKey(params.seed))
    if (i.record === 'device-info') {
      const envelope = encryptDeviceInfo({ ...params, info: i.value })
      return { key, envelope, opened: decryptDeviceInfo({ ...params, envelope }) }
    }
    const envelope = encryptDeviceLocation({ ...params, nonce: i.nonce, location: i.value as LocationData })
    return { key, envelope, opened: decryptDeviceLocation({ ...params, nonce: i.nonce, envelope }) }
  },
  'static-dh': (i) => {
    injectRandom(i.random)
    const sender = deriveAllKeys(unhex(i.senderSeed)).encryption
    const recipient = deriveAllKeys(unhex(i.recipientSeed)).encryption
    const sealed = encryptForFriend(i.plaintext, sender.privateKey, recipient.publicKey, i.context)
    return {
      aesKey: hex(
        deriveAesKeyFromSharedSecret(
          deriveSharedSecret(sender.privateKey, recipient.publicKey),
          i.context,
        ),
      ),
      ...sealed,
      opened: decryptFromFriend(
        sealed.ciphertext,
        sealed.nonce,
        recipient.privateKey,
        sender.publicKey,
        i.context,
      ),
    }
  },
  'collection-share': (i) => {
    injectRandom(i.random)
    const owner = deriveAllKeys(unhex(i.ownerSeed)).encryption
    const recipient = deriveAllKeys(unhex(i.recipientSeed)).encryption
    const envelope = sealCollectionShare({
      share: {
        collectionId: i.collectionId,
        scheme: i.scheme,
        ...(i.scheme === 'user-e2ee'
          ? {
              key: deriveCollectionKey(unhex(i.ownerSeed), i.collectionId, i.keyVersion),
              keyVersion: i.keyVersion,
            }
          : {}),
      },
      ownerPrivateKey: owner.privateKey,
      recipientPublicKey: recipient.publicKey,
    })
    const opened = openCollectionShare({
      envelope,
      recipientPrivateKey: recipient.privateKey,
      senderPublicKey: owner.publicKey,
    })
    return {
      ...envelope,
      opened: { ...opened, ...(opened.key ? { key: hex(opened.key) } : {}) },
    }
  },
  'friend-share-v2': async (i) => {
    injectRandom(i.random)
    const sender = deriveAllKeys(unhex(i.senderSeed))
    const recipient = deriveAllKeys(unhex(i.recipientSeed))
    const binding = i.binding as FriendShareBinding
    const blob = await encryptForFriendV2({
      plaintext: i.plaintext,
      mySigningPrivateKey: sender.signing.privateKey,
      friendEncryptionPublicKey: recipient.encryption.publicKey,
      binding,
    })
    return {
      blob,
      opened: decryptForFriendV2({
        blob,
        myEncryptionPrivateKey: recipient.encryption.privateKey,
        senderSigningPublicKey: sender.signing.publicKey,
        binding,
      }),
    }
  },
  'relationship-id': (i) => ({ id: buildRelationshipId(i.a, i.b), swapped: buildRelationshipId(i.b, i.a) }),
  'prf-salt': () => ({ salt: hex(derivePrfSalt()) }),
  'passkey-slot': async (i) => {
    injectRandom(i.random)
    const seed = unhex(i.seed)
    const identity = deriveAllKeys(seed).signing
    const slot = await buildWrappedKmSlot({
      seed,
      prfOutput: unhex(i.prfOutput),
      userId: i.userId,
      credentialId: i.credentialId,
      identitySigningPrivateKey: identity.privateKey,
    })
    const verified = verifyWrappedKmSlot({
      slot,
      userId: i.userId,
      identitySigningPublicKey: identity.publicKey,
    })
    return {
      wrapKey: hex(deriveWrapKey(unhex(i.prfOutput))),
      slot,
      verified,
      unwrappedSeed: hex(
        unwrapKmFromSlot({
          slot,
          prfOutput: unhex(i.prfOutput),
          userId: i.userId,
          verifiedSignature: true,
        }),
      ),
    }
  },
  'device-transfer': async (i) => {
    injectRandom(i.random)
    const seed = unhex(i.seed)
    const identity = deriveAllKeys(seed).signing
    const senderPrivate = unhex(i.senderEphemeralPrivateKey)
    const receiverPrivate = unhex(i.receiverEphemeralPrivateKey)
    const senderPublic = x25519.getPublicKey(senderPrivate)
    const receiverPublic = x25519.getPublicKey(receiverPrivate)
    const payload = await sealSeedForTransfer({
      seed,
      senderEphemeralPrivate: senderPrivate,
      senderEphemeralPublic: senderPublic,
      receiverEphemeralPublic: receiverPublic,
      sessionId: i.sessionId,
      senderIdentityPrivateKey: identity.privateKey,
    })
    return {
      receiverEphemeralPublicKey: bytesToBase64(receiverPublic),
      sas: deriveSAS(receiverPublic, senderPublic, i.sessionId),
      sasSwapped: deriveSAS(senderPublic, receiverPublic, i.sessionId),
      payload,
      openedSeed: hex(
        openTransferredSeed({
          payload,
          receiverEphemeralPrivate: receiverPrivate,
          receiverEphemeralPublic: receiverPublic,
          sessionId: i.sessionId,
          senderIdentityPublicKey: identity.publicKey,
        }),
      ),
    }
  },
  'safety-number': (i) => {
    const a = bytesToBase64(deriveAllKeys(unhex(i.seedA)).signing.publicKey)
    const b = bytesToBase64(deriveAllKeys(unhex(i.seedB)).signing.publicKey)
    return { number: deriveSafetyNumber(a, b), swapped: deriveSafetyNumber(b, a) }
  },
  'compare-bytes': (i) => ({ sign: Math.sign(compareBytes(unhex(i.a), unhex(i.b))) }),
  'canonical-json': (i) => {
    try {
      return { json: canonicalJson(i.value) }
    } catch (err) {
      return { error: (err as Error).name }
    }
  },
  'signable-v1': async (i) => {
    const keys = deriveAllKeys(unhex(i.seed)).signing
    const message = buildSignableMessage(i.type, i.payload)
    const signature = await sign(message, keys.privateKey)
    return { message, signature, verified: verify(message, signature, keys.publicKey) }
  },
  'signable-v2': async (i) => {
    const keys = deriveAllKeys(unhex(i.seed)).signing
    const message = buildClientSignableV2(i.envelope as SignableEnvelopeV2)
    const signature = await sign(message, keys.privateKey)
    return { message, signature, verified: verify(message, signature, keys.publicKey) }
  },
}

afterEach(() => {
  vi.restoreAllMocks()
})

describe('identity known-answer vectors', () => {
  test.each(file.vectors.map((v) => [v.name, v] as const))('%s', async (_name, vector) => {
    const actual = await kinds[vector.kind](vector.input)
    if (UPDATE && !vector.standard) vector.expected = actual
    expect(actual).toEqual(vector.expected)
  })

  test('every kind has a vector', () => {
    const covered = new Set(file.vectors.map((v) => v.kind))
    expect(Object.keys(kinds).filter((k) => !covered.has(k))).toEqual([])
  })

  test.runIf(UPDATE)('writes regenerated vectors', () => {
    writeFileSync(VECTORS_PATH, JSON.stringify(file, null, 2) + '\n')
  })
})
