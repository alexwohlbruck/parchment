import { db } from '../../db'
import {
  collections,
  bookmarksCollections,
  encryptedPoints,
} from '../../schema/library.schema'
import { and, eq, sql, notExists } from 'drizzle-orm'
import { emit } from '../realtime/emit'
import { CollectionMetadata, Collection } from '../../types/library.types'
import type { CollectionScheme } from '../../schema/library.schema'
import { generateId } from '../../lib/id'
import { bookmarks as bookmarksSchema } from '../../schema/library.schema'
import { inArray } from 'drizzle-orm'
import { rewrapShareEnvelopes } from './collection-rotation.service'
import {
  CollectionVersionConflictError,
  SchemeAlreadySetError,
  SchemeChangeMetadataError,
} from './collection.errors'
import { CLEARED_METADATA, withoutPublicToken } from './collections.service'

export interface ChangeCollectionSchemeParams {
  collectionId: string
  userId: string
  targetScheme: CollectionScheme
  newMetadataKeyVersion: number

  /** UPGRADE: the metadata envelope under the new collection key. */
  newMetadataEncrypted?: string

  /** DOWNGRADE: the decrypted metadata, stored in the cleartext columns. */
  metadata?: CollectionMetadata

  /**
   * UPGRADE (server-key → user-e2ee): the client has already encrypted
   * every existing bookmark under the new collection key. We insert these
   * as encrypted_points and tear down the cleartext bookmarks.
   */
  newEncryptedPoints?: Array<{
    id?: string
    encryptedData: string
    nonce: string
  }>

  /**
   * DOWNGRADE (user-e2ee → server-key): the client decrypted every
   * encrypted_point and now hands us plaintext bookmark rows to insert.
   * The spatial coordinate is sent as separate lat/lng so the server can
   * regenerate PostGIS geometry from the pair.
   */
  newBookmarks?: Array<{
    id?: string
    externalIds: Record<string, string>
    name: string
    address?: string | null
    lat: number
    lng: number
    icon?: string
    iconPack?: 'lucide' | 'maki'
    iconColor?: string
    frequentType?: string | null
  }>

  /** Rewrapped per-recipient share envelopes after the scheme change. */
  updatedShareEnvelopes: Array<{
    recipientHandle: string
    encryptedData: string
    nonce: string
  }>

  /**
   * Compare-and-swap token. When provided, the server refuses the switch if
   * the collection's current `updated_at` doesn't match. This prevents two
   * concurrent devices from racing scheme changes and silently clobbering
   * each other — whichever one loses the CAS must refetch and rebuild its
   * rotation bundle against the fresh state. ISO-8601 string to avoid
   * timezone-trip bugs crossing the JSON boundary.
   */
  expectedUpdatedAt?: string
}

/**
 * Change a collection's encryption scheme atomically.
 *
 * Upgrade (server-key → user-e2ee):
 *   - Unlink the collection's cleartext bookmarks and delete the ones filed
 *     nowhere else — the client packaged their data into the new
 *     encrypted_points batch.
 *   - Insert the new encrypted_points.
 *   - Flip `scheme`, clear any public link (disallowed on user-e2ee), and
 *     mirror `is_sensitive=true` for the compat shim.
 *
 * Downgrade (user-e2ee → server-key):
 *   - Delete all encrypted_points for the collection.
 *   - Insert new `bookmarks` rows + `bookmarks_collections` pivot entries
 *     from the plaintext payload.
 *   - Flip `scheme` + `is_sensitive=false`.
 *
 * Metadata moves with the scheme: an upgrade swaps the cleartext columns
 * for the new envelope, a downgrade does the reverse. Both paths bump
 * `metadata_key_version` and update every remaining share's envelope.
 *
 * Owner-only. Returns the updated collection; null when not found.
 */
export async function changeCollectionScheme(
  params: ChangeCollectionSchemeParams,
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

    if (current.scheme === params.targetScheme) {
      throw new SchemeAlreadySetError(params.targetScheme)
    }

    const toE2ee = params.targetScheme === 'user-e2ee'
    if (toE2ee ? !params.newMetadataEncrypted : !params.metadata) {
      throw new SchemeChangeMetadataError(params.targetScheme)
    }

    // CAS guard: if the caller staged this rotation against a specific
    // snapshot of the collection, refuse to apply when the row has moved.
    // Compare Date-object times rather than ISO strings — Postgres can emit
    // slightly different ISO formats than JavaScript Date.toISOString().
    if (params.expectedUpdatedAt !== undefined) {
      const expectedMs = Date.parse(params.expectedUpdatedAt)
      if (
        Number.isNaN(expectedMs) ||
        current.updatedAt.getTime() !== expectedMs
      ) {
        throw new CollectionVersionConflictError(
          current.updatedAt,
          params.expectedUpdatedAt,
        )
      }
    }

    // Collection-level swap is the same in both directions.
    const [updatedCollection] = await tx
      .update(collections)
      .set({
        scheme: params.targetScheme,
        isSensitive: toE2ee,
        ...(toE2ee
          ? { ...CLEARED_METADATA, metadataEncrypted: params.newMetadataEncrypted }
          : { ...params.metadata, metadataEncrypted: null }),
        metadataKeyVersion: params.newMetadataKeyVersion,
        // Public links are only allowed on server-key. Downgrading preserves
        // whatever token existed (or null); upgrading clears any token.
        publicToken: toE2ee ? null : current.publicToken,
        publicRole: toE2ee ? null : current.publicRole,
        updatedAt: new Date(),
      })
      .where(eq(collections.id, params.collectionId))
      .returning()

    if (toE2ee) {
      // --- UPGRADE: cleartext bookmarks → encrypted_points ---
      // Get bookmark ids linked to this collection so we can clean them up.
      const links = await tx
        .select({ bookmarkId: bookmarksCollections.bookmarkId })
        .from(bookmarksCollections)
        .where(eq(bookmarksCollections.collectionId, params.collectionId))
      const bookmarkIds = links.map((l) => l.bookmarkId)

      await tx
        .delete(bookmarksCollections)
        .where(eq(bookmarksCollections.collectionId, params.collectionId))

      // The cleartext copy of a place filed only here goes, whoever added it;
      // one still filed in another collection stays there.
      if (bookmarkIds.length > 0) {
        await tx
          .delete(bookmarksSchema)
          .where(
            and(
              inArray(bookmarksSchema.id, bookmarkIds),
              notExists(
                tx
                  .select({ id: bookmarksCollections.bookmarkId })
                  .from(bookmarksCollections)
                  .where(eq(bookmarksCollections.bookmarkId, bookmarksSchema.id)),
              ),
            ),
          )
      }

      if (params.newEncryptedPoints && params.newEncryptedPoints.length > 0) {
        await tx.insert(encryptedPoints).values(
          params.newEncryptedPoints.map((p) => ({
            id: p.id ?? generateId(),
            collectionId: params.collectionId,
            userId: params.userId,
            encryptedData: p.encryptedData,
            nonce: p.nonce,
          })),
        )
      }
    } else {
      // --- DOWNGRADE: encrypted_points → cleartext bookmarks ---
      await tx
        .delete(encryptedPoints)
        .where(eq(encryptedPoints.collectionId, params.collectionId))

      if (params.newBookmarks && params.newBookmarks.length > 0) {
        // Insert bookmarks. Geometry is built from lat/lng on the DB side
        // using the existing spatial helper shape (raw SQL since drizzle
        // doesn't model ST_MakePoint ergonomically).
        for (const bm of params.newBookmarks) {
          const bookmarkId = bm.id ?? generateId()
          await tx.execute(
            sql`INSERT INTO bookmarks
              (id, external_ids, name, address, geometry, icon, icon_pack, icon_color, preset_type, user_id)
              VALUES (
                ${bookmarkId},
                ${JSON.stringify(bm.externalIds)}::jsonb,
                ${bm.name},
                ${bm.address ?? null},
                ST_SetSRID(ST_MakePoint(${bm.lng}, ${bm.lat}), 4326),
                ${bm.icon ?? 'map-pin'},
                ${bm.iconPack ?? 'lucide'},
                ${bm.iconColor ?? '#F43F5E'},
                ${bm.frequentType ?? null},
                ${params.userId}
              )`,
          )
          await tx.insert(bookmarksCollections).values({
            bookmarkId,
            collectionId: params.collectionId,
          })
        }
      }
    }

    await rewrapShareEnvelopes(
      tx,
      params.userId,
      params.collectionId,
      params.updatedShareEnvelopes,
    )

    return updatedCollection ?? null
  })
  if (result) {
    await emit.collection('collection:scheme-changed', withoutPublicToken(result), result.id)
  }
  return result
}

// ===== Public Link Sharing =====
