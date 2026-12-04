/**
 * Collection-key rotation orchestrator.
 *
 * Runs on the owner's device when a user-e2ee collection's share set
 * changes in a way that needs to invalidate old keys — primarily when a
 * recipient is removed and we want the revoke to actually revoke (not
 * just delete a row while leaving the recipient's cached key valid).
 *
 * The flow in order:
 *
 *   1. Decrypt the current metadata + every encrypted point under the
 *      current key (version N, derived from the seed).
 *   2. Advance to version N+1 — derive a fresh key.
 *   3. Re-encrypt metadata + points under the new key.
 *   4. Seal the new key into each remaining recipient's share envelope.
 *      Revoked recipients get none; their share row is deleted in the
 *      same batch.
 *   5. POST the whole batch to the `/rotate-key` endpoint. The server
 *      runs it as a single DB transaction so no caller sees a
 *      half-rotated collection.
 *
 * The server is opaque to the whole process — it just swaps ciphertext.
 *
 * Analogous shape to `key-rotation.service.ts`; the two should be kept visually
 * similar when either is edited.
 */

import { api } from '@/lib/api'
import { deriveCollectionKey } from '@/lib/identity/key-derivation'
import { sealForRecipients } from '@/lib/identity/collection-share'
import {
  encryptEnvelopeString,
  decryptEnvelopeString,
} from '@/lib/identity/crypto-envelope'
import {
  collectionPointAAD,
  decryptCollectionMetadata,
  encryptCollectionMetadata,
} from '@/lib/identity/library-crypto'
import { getSeed } from '@/lib/identity/key-storage'
import type { Collection } from '@/types/library.types'

/** One point in the collection, as fetched from the server. */
export interface EncryptedPointRow {
  id: string
  encryptedData: string
  nonce: string
}

/** One outgoing share on the collection, as fetched from the server. */
export interface OutgoingShareRow {
  id: string
  recipientHandle: string
  /** Friend's long-term X25519 pubkey (base64). Needed to rewrap. */
  recipientEncryptionKey: string
}

/** What the caller passes in. All the server-side state is already fetched. */
export interface RotateCollectionKeyInput {
  collection: Collection
  ownerUserId: string
  /** Current encrypted points in the collection. Fetched by caller. */
  currentPoints: EncryptedPointRow[]
  /** Remaining recipients AFTER the revoke. */
  remainingShares: OutgoingShareRow[]
  /** Friend handles being revoked. Their shares are deleted in the batch. */
  revokeRecipientHandles: string[]
  /**
   * Owner's long-term X25519 private key. Used as the static-DH sender
   * key when rewrapping the new collection key for each recipient. The
   * owner's identity store already holds this; pass it in so this
   * function stays side-effect-free beyond the single HTTP call.
   */
  ownerEncryptionPrivateKey: Uint8Array
  /** Optional: UI hook for progress indication. */
  onProgress?: (phase: CollectionRotationPhase, pctInPhase: number) => void
}

export type CollectionRotationPhase =
  | 'decrypting'
  | 'encrypting'
  | 'rewrapping'
  | 'committing'
  | 'done'

/**
 * Run the full rotate-on-revoke flow. Returns the server's view of the
 * updated collection on success.
 */
export async function rotateCollectionKey(
  input: RotateCollectionKeyInput,
): Promise<Collection> {
  const {
    collection,
    ownerUserId,
    currentPoints,
    remainingShares,
    revokeRecipientHandles,
    ownerEncryptionPrivateKey,
    onProgress,
  } = input

  const seed = await getSeed()
  if (!seed) throw new Error('No seed — cannot rotate collection key')

  const oldVersion = collection.metadataKeyVersion ?? 1
  const newVersion = oldVersion + 1
  const oldKey = deriveCollectionKey(seed, collection.id, oldVersion)
  const newKey = deriveCollectionKey(seed, collection.id, newVersion)

  // ---- Phase 1: decrypt everything under the old key ----
  onProgress?.('decrypting', 0)
  const plaintextPoints = currentPoints.map((p, i) => {
    const plaintext = decryptEnvelopeString({
      envelope: p.encryptedData,
      key: oldKey,
      aad: collectionPointAAD({
        collectionId: collection.id,
        pointId: p.id,
        ownerUserId,
      }),
    })
    onProgress?.('decrypting', (i + 1) / Math.max(1, currentPoints.length))
    return { id: p.id, plaintext }
  })

  const metadata = collection.metadataEncrypted
    ? decryptCollectionMetadata({
        envelope: collection.metadataEncrypted,
        source: { seed },
        userId: ownerUserId,
        collectionId: collection.id,
        keyVersion: oldVersion,
      })
    : null

  // ---- Phase 2: re-encrypt everything under the new key ----
  onProgress?.('encrypting', 0)
  const newMetadataEncrypted = metadata
    ? encryptCollectionMetadata({
        metadata,
        source: { seed },
        userId: ownerUserId,
        collectionId: collection.id,
        keyVersion: newVersion,
      })
    : ''

  const newEncryptedPoints = plaintextPoints.map((p, i) => {
    const envelope = encryptEnvelopeString({
      plaintext: p.plaintext,
      key: newKey,
      aad: collectionPointAAD({
        collectionId: collection.id,
        pointId: p.id,
        ownerUserId,
      }),
    })
    onProgress?.('encrypting', (i + 1) / Math.max(1, plaintextPoints.length))
    return { id: p.id, encryptedData: envelope, nonce: '' }
  })

  // ---- Phase 3: seal the new key for each remaining recipient ----
  onProgress?.('rewrapping', 0)
  const updatedShareEnvelopes = sealForRecipients({
    share: {
      collectionId: collection.id,
      scheme: 'user-e2ee',
      key: newKey,
      keyVersion: newVersion,
    },
    ownerPrivateKey: ownerEncryptionPrivateKey,
    recipients: remainingShares,
    onEach: (done, total) => onProgress?.('rewrapping', done / total),
  })

  // ---- Phase 4: commit server-side in one transaction ----
  onProgress?.('committing', 0)
  const { data } = await api.post<Collection>(
    `/library/collections/${collection.id}/rotate-key`,
    {
      newMetadataEncrypted,
      newMetadataKeyVersion: newVersion,
      newEncryptedPoints,
      updatedShareEnvelopes,
      revokeRecipientHandles,
    },
  )
  onProgress?.('committing', 1)
  onProgress?.('done', 1)
  return data
}

