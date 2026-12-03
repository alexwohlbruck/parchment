import { db } from '../../db'
import { collections, encryptedPoints } from '../../schema/library.schema'
import { shares, incomingShares } from '../../schema/shares.schema'
import { and, eq } from 'drizzle-orm'
import { emit } from '../realtime/emit'
import { Collection } from '../../types/library.types'
import { inArray } from 'drizzle-orm'
import { RotationStaleError, RotationVersionError } from './collection.errors'
import { withoutPublicToken } from './collections.service'

/**
 * Swap each remaining recipient's envelope on the outgoing share and on the
 * same-server mirror row. Cross-server recipients' rows live on their peer.
 */
export async function rewrapShareEnvelopes(
  tx: Parameters<Parameters<typeof db.transaction>[0]>[0],
  ownerId: string,
  collectionId: string,
  envelopes: Array<{ recipientHandle: string; encryptedData: string; nonce: string }>,
) {
  for (const env of envelopes) {
    const updated = await tx
      .update(shares)
      .set({ encryptedData: env.encryptedData, nonce: env.nonce })
      .where(
        and(
          eq(shares.userId, ownerId),
          eq(shares.resourceType, 'collection'),
          eq(shares.resourceId, collectionId),
          eq(shares.recipientHandle, env.recipientHandle),
        ),
      )
      .returning({ id: shares.id })
    if (updated.length === 0) continue
    await tx
      .update(incomingShares)
      .set({ encryptedData: env.encryptedData, nonce: env.nonce })
      .where(inArray(incomingShares.shareId, updated.map((r) => r.id)))
  }
}

/**
 * Payload the owner's client sends after building the new rotation locally.
 *
 * `metadataKeyVersion` is the NEW version (typically old + 1). Every
 * ciphertext (collection metadata + all encrypted points + every remaining
 * friend-share envelope) is already encrypted under the new key by the
 * owner's device. The server's only job is to atomically swap them in.
 *
 * `revokeRecipientHandles` are the handles whose shares must be deleted in
 * the same transaction — that's the actual "revoke" operation. Anyone not
 * listed gets their `shares.encryptedData` updated to the new rewrapped
 * value from `updatedShareEnvelopes`.
 */
export interface RotateCollectionKeyParams {
  collectionId: string
  userId: string
  newMetadataEncrypted: string
  newMetadataKeyVersion: number
  /** Every stored point, by its existing id: the point AAD binds the id. */
  newEncryptedPoints: Array<{
    id: string
    encryptedData: string
    nonce: string
  }>
  /** One envelope for each recipient who is not being revoked. */
  updatedShareEnvelopes: Array<{
    recipientHandle: string
    encryptedData: string
    nonce: string
  }>
  revokeRecipientHandles: string[]
}

function sameMembers(a: string[], b: string[]): boolean {
  const set = new Set(a)
  return set.size === new Set(b).size && b.every((x) => set.has(x))
}

/**
 * Apply a complete collection-key rotation in a single transaction.
 *
 * Every write (metadata, points, share envelopes, revoked shares) is staged
 * by the client under the NEW key before calling this endpoint. The server
 * never sees plaintext and doesn't need to understand key derivation — it
 * just swaps ciphertext rows atomically so no caller ever observes a
 * half-rotated collection.
 *
 * Owner-only. No-op + null if the collection doesn't exist or isn't owned
 * by `userId`.
 */
export async function rotateCollectionKey(
  params: RotateCollectionKeyParams,
): Promise<Collection | null> {
  const result = await db.transaction(async (tx) => {
    const [current] = await tx
      .select()
      .from(collections)
      .where(
        and(
          eq(collections.id, params.collectionId),
          eq(collections.userId, params.userId),
        ),
      )
      .limit(1)
    if (!current) return null

    if (params.newMetadataKeyVersion <= current.metadataKeyVersion) {
      throw new RotationVersionError(
        current.metadataKeyVersion,
        params.newMetadataKeyVersion,
      )
    }

    // 1. Swap the collection metadata envelope + version. Also clears any
    //    public-link token — public links are only valid on server-key
    //    collections, and a rotation usually accompanies a scheme or
    //    membership change where the old token's trust context no longer
    //    applies.
    const [updatedCollection] = await tx
      .update(collections)
      .set({
        metadataEncrypted: params.newMetadataEncrypted,
        metadataKeyVersion: params.newMetadataKeyVersion,
        publicToken: null,
        publicRole: null,
        updatedAt: new Date(),
      })
      .where(eq(collections.id, params.collectionId))
      .returning()

    // 2. Replace every point. The bundle must cover exactly the stored set,
    //    or a point added meanwhile would be lost.
    const removed = await tx
      .delete(encryptedPoints)
      .where(eq(encryptedPoints.collectionId, params.collectionId))
      .returning({ id: encryptedPoints.id })
    if (
      !sameMembers(
        removed.map((p) => p.id),
        params.newEncryptedPoints.map((p) => p.id),
      )
    ) {
      throw new RotationStaleError('points')
    }

    if (params.newEncryptedPoints.length > 0) {
      await tx.insert(encryptedPoints).values(
        params.newEncryptedPoints.map((p) => ({
          id: p.id,
          collectionId: params.collectionId,
          userId: params.userId,
          encryptedData: p.encryptedData,
          nonce: p.nonce,
        })),
      )
    }

    // 3. Every recipient who keeps access needs the new key.
    const existingShares = await tx
      .select({ recipientHandle: shares.recipientHandle })
      .from(shares)
      .where(
        and(
          eq(shares.userId, params.userId),
          eq(shares.resourceType, 'collection'),
          eq(shares.resourceId, params.collectionId),
        ),
      )
    const kept = existingShares
      .map((r) => r.recipientHandle)
      .filter((h) => !params.revokeRecipientHandles.includes(h))
    if (
      !sameMembers(
        kept,
        params.updatedShareEnvelopes.map((e) => e.recipientHandle),
      )
    ) {
      throw new RotationStaleError('shares')
    }

    await rewrapShareEnvelopes(
      tx,
      params.userId,
      params.collectionId,
      params.updatedShareEnvelopes,
    )

    if (params.revokeRecipientHandles.length > 0) {
      const revoked = await tx
        .delete(shares)
        .where(
          and(
            eq(shares.userId, params.userId),
            eq(shares.resourceType, 'collection'),
            eq(shares.resourceId, params.collectionId),
            inArray(shares.recipientHandle, params.revokeRecipientHandles),
          ),
        )
        .returning({ id: shares.id })
      if (revoked.length > 0) {
        await tx
          .delete(incomingShares)
          .where(inArray(incomingShares.shareId, revoked.map((r) => r.id)))
      }
    }

    return updatedCollection ?? null
  })
  if (result) {
    await emit.collection('collection:rotated', withoutPublicToken(result), result.id)
  }
  return result
}

// ===== Scheme switch (server-key ↔ user-e2ee) =====
