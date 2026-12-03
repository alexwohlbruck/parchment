import { db } from '../../db'
import {
  collections,
  collectionArchives,
  bookmarksCollections,
  encryptedPoints,
} from '../../schema/library.schema'
import { shares, incomingShares, ShareRole } from '../../schema/shares.schema'
import { and, eq, sql, notExists } from 'drizzle-orm'
import { grantsLocalAccess } from './collection-access.service'
import { emit } from '../realtime/emit'
import { resolveCollectionRecipients } from '../realtime/recipients.service'
import {
  CreateCollectionParams,
  CollectionMetadata,
  CollectionUpdate,
  NewCollection,
  Collection,
  CollectionForUser,
  CollectionWithAccess,
  SharedCollection,
  PublicLink,
} from '../../types/library.types'
import type { CollectionScheme } from '../../schema/library.schema'
import { generateId } from '../../lib/id'
import { bookmarks as bookmarksSchema } from '../../schema/library.schema'
import { inArray } from 'drizzle-orm'
import { createSelectFieldsWithGeometry } from './geometry-sql'
import { randomBytes } from 'node:crypto'
import { PlaintextMetadataOnE2eeError } from './collection.errors'

// Automatically generate bookmark select fields - no manual field listing needed!
export const bookmarkSelectFields = createSelectFieldsWithGeometry(bookmarksSchema)

/** A collection row for an event that reaches more people than its owner. */
export function withoutPublicToken<T extends { publicToken?: string | null }>(
  collection: T,
): Omit<T, 'publicToken'> {
  const { publicToken: _, ...rest } = collection
  return rest
}

/** Joins in when `userId` archived the collection, null if they haven't. */
function archivedBy(userId: string) {
  return and(
    eq(collectionArchives.collectionId, collections.id),
    eq(collectionArchives.userId, userId),
  )
}

export async function getCollections(userId: string) {
  const rows = await db
    .select({ collection: collections, archivedAt: collectionArchives.archivedAt })
    .from(collections)
    .leftJoin(collectionArchives, archivedBy(userId))
    .where(eq(collections.userId, userId))
  return rows.map((r) => ({ ...r.collection, archivedAt: r.archivedAt }))
}

/** The ids among `ids` whose collections are user-e2ee. */
export async function findPrivateCollectionIds(ids: string[]): Promise<string[]> {
  if (ids.length === 0) return []
  const rows = await db
    .select({ id: collections.id })
    .from(collections)
    .where(and(inArray(collections.id, ids), eq(collections.scheme, 'user-e2ee')))
  return rows.map((r) => r.id)
}

export async function getCollectionById(id: string, userId: string) {
  return (
    await db
      .select()
      .from(collections)
      .where(and(eq(collections.id, id), eq(collections.userId, userId)))
  )[0]
}

/**
 * Fetch a collection the caller can see — either owns it OR has an active
 * incoming_shares row on it. When returned as a share, the caller's role
 * and the share envelope (needed to decrypt metadata) are attached.
 * Returns null if the caller has no access at all (do not leak existence).
 */
export async function getAccessibleCollection(
  id: string,
  userId: string,
): Promise<CollectionWithAccess | null> {
  const [row] = await db
    .select({ collection: collections, archivedAt: collectionArchives.archivedAt })
    .from(collections)
    .leftJoin(collectionArchives, archivedBy(userId))
    .where(eq(collections.id, id))
    .limit(1)
  if (!row) return null
  const collection = { ...row.collection, archivedAt: row.archivedAt }

  if (collection.userId === userId) {
    return { ...collection, role: 'owner' }
  }

  const [share] = await db
    .select({
      role: incomingShares.role,
      encryptedData: incomingShares.encryptedData,
      nonce: incomingShares.nonce,
      senderHandle: incomingShares.senderHandle,
    })
    .from(incomingShares)
    .where(
      and(
        eq(incomingShares.userId, userId),
        eq(incomingShares.resourceType, 'collection'),
        eq(incomingShares.resourceId, id),
        grantsLocalAccess(),
      ),
    )
    .limit(1)
  if (!share) return null

  return {
    ...collection,
    publicToken: null,
    role: share.role,
    shareEnvelope: { encryptedData: share.encryptedData, nonce: share.nonce },
    senderHandle: share.senderHandle,
  }
}

/**
 * List every collection shared TO `userId` (via `incoming_shares`), joined
 * with the underlying collection row, the recipient's role, and the share
 * envelope needed to decrypt shared metadata. Owners' own collections are
 * NOT included — callers merge this with `getCollections` to assemble a
 * full library view.
 */
export async function getSharedCollections(
  userId: string,
): Promise<SharedCollection[]> {
  const rows = await db
    .select({
      collection: collections,
      archivedAt: collectionArchives.archivedAt,
      role: incomingShares.role,
      encryptedData: incomingShares.encryptedData,
      nonce: incomingShares.nonce,
      senderHandle: incomingShares.senderHandle,
    })
    .from(incomingShares)
    .innerJoin(collections, eq(collections.id, incomingShares.resourceId))
    .leftJoin(collectionArchives, archivedBy(userId))
    .where(
      and(
        eq(incomingShares.userId, userId),
        eq(incomingShares.resourceType, 'collection'),
        grantsLocalAccess(),
      ),
    )

  return rows.map((r) => ({
    ...r.collection,
    publicToken: null,
    archivedAt: r.archivedAt,
    role: r.role,
    shareEnvelope: { encryptedData: r.encryptedData, nonce: r.nonce },
    senderHandle: r.senderHandle,
  }))
}

/**
 * Create a single starter collection for a freshly-registered user. Called
 * from the user-creation hook. The client names it in the user's language
 * the first time it loads a library with an unnamed owner collection.
 */
export async function createInitialCollection(userId: string) {
  const [inserted] = await db
    .insert(collections)
    .values({
      id: generateId(),
      isPublic: false,
      userId,
    })
    .returning()
  return inserted
}

export const CLEARED_METADATA: Required<CollectionMetadata> = {
  name: null,
  description: null,
  icon: null,
  iconPack: null,
  iconColor: null,
}

/**
 * The columns a metadata write touches under `scheme`. A server-key write
 * with cleartext fields also drops any legacy envelope, which is how
 * clients migrate rows written before metadata followed the scheme.
 */
export function resolveMetadataWrite(
  scheme: CollectionScheme,
  updates: CollectionUpdate,
): Partial<NewCollection> {
  const { name, description, icon, iconPack, iconColor, metadataEncrypted, isPublic } =
    updates
  const cleartext = { name, description, icon, iconPack, iconColor }
  const hasCleartext = Object.values(cleartext).some((v) => v !== undefined)

  if (scheme === 'user-e2ee') {
    if (hasCleartext) throw new PlaintextMetadataOnE2eeError()
    return { metadataEncrypted, isPublic }
  }
  return hasCleartext
    ? { ...cleartext, metadataEncrypted: null, isPublic }
    : { metadataEncrypted, isPublic }
}

/**
 * A user-e2ee collection is created without metadata: its key is derived from
 * the id, so the client seals the metadata once the id exists.
 */
export async function createCollection(params: CreateCollectionParams) {
  const {
    userId,
    isPublic,
    metadataKeyVersion,
    scheme = 'server-key',
    ...metadata
  } = params
  const newCollection: NewCollection = {
    id: generateId(),
    ...resolveMetadataWrite(scheme, metadata),
    scheme,
    isSensitive: scheme === 'user-e2ee',
    metadataKeyVersion: metadataKeyVersion ?? 1,
    isPublic: isPublic ?? false,
    userId,
  }

  const [inserted] = await db
    .insert(collections)
    .values(newCollection)
    .returning()
  // Owner-only at creation; no share rows exist yet. The resolver still
  // looks them up but returns only the owner — keeps the emit site
  // uniform with `updateCollection` etc.
  await emit.collection('collection:created', withoutPublicToken(inserted), inserted.id)
  return inserted
}

export async function updateCollection(
  id: string,
  userId: string,
  updates: CollectionUpdate,
) {
  const current = await getCollectionById(id, userId)
  if (!current) return undefined

  // Pinning the scheme makes a concurrent scheme switch fail this write
  // rather than land metadata in the wrong form.
  const [updatedCollection] = await db
    .update(collections)
    .set({
      ...resolveMetadataWrite(current.scheme, updates),
      updatedAt: new Date(),
    })
    .where(
      and(
        eq(collections.id, id),
        eq(collections.userId, userId),
        eq(collections.scheme, current.scheme),
      ),
    )
    .returning()

  if (updatedCollection) {
    await emit.collection(
      'collection:updated',
      withoutPublicToken(updatedCollection),
      updatedCollection.id,
    )
  }

  return updatedCollection
}

export async function deleteCollection(id: string, userId: string) {
  // Resolve recipients BEFORE the delete — once the share rows are gone
  // we can't reconstruct who had access. Emit AFTER the commit so we
  // don't notify on a rolled-back delete.
  const recipientsBefore = await resolveCollectionRecipients(id)

  const deleted = await db.transaction(async (tx) => {
    await tx
      .delete(bookmarksCollections)
      .where(eq(bookmarksCollections.collectionId, id))

    const [row] = await tx
      .delete(collections)
      .where(and(eq(collections.id, id), eq(collections.userId, userId)))
      .returning()

    if (!row) return undefined

    // Drop every dangling share row. The outgoing `shares` rows were
    // created by this owner; the mirrored `incoming_shares` rows live
    // on recipients' user_ids and match by resource_id. Both are purely
    // bookkeeping — the collection they refer to is gone.
    await tx
      .delete(shares)
      .where(
        and(
          eq(shares.userId, userId),
          eq(shares.resourceType, 'collection'),
          eq(shares.resourceId, id),
        ),
      )
    await tx
      .delete(incomingShares)
      .where(
        and(
          eq(incomingShares.resourceType, 'collection'),
          eq(incomingShares.resourceId, id),
        ),
      )

    return row
  })

  if (deleted) {
    // Use the pre-resolved recipient set directly rather than going
    // through the emit helper (whose resolver would return empty now).
    const { publish } = await import('../realtime/event-bus.service')
    publish('collection:deleted', { id }, recipientsBefore)
  }

  return deleted
}

/**
 * Archiving is the caller's own filing, so any role may do it and the event
 * reaches only the caller's devices. Returns null when they can't see it.
 */
export async function setCollectionArchived(
  id: string,
  userId: string,
  archived: boolean,
): Promise<{ id: string; archivedAt: Date | null } | null> {
  const collection = await getAccessibleCollection(id, userId)
  if (!collection) return null

  let archivedAt: Date | null = null
  if (archived) {
    const [row] = await db
      .insert(collectionArchives)
      .values({ userId, collectionId: id })
      .onConflictDoUpdate({
        target: [collectionArchives.userId, collectionArchives.collectionId],
        set: { archivedAt: collection.archivedAt ?? new Date() },
      })
      .returning()
    archivedAt = row.archivedAt
  } else {
    await db
      .delete(collectionArchives)
      .where(
        and(
          eq(collectionArchives.userId, userId),
          eq(collectionArchives.collectionId, id),
        ),
      )
  }

  const result = { id, archivedAt }
  const { publish } = await import('../realtime/event-bus.service')
  publish('collection:archive-changed', result, {
    localUserIds: [userId],
    remoteHandles: [],
  })
  return result
}

// ===== Bookmarks in Collections =====

export async function getBookmarksInCollection(
  collectionId: string,
  userId: string,
) {
  // The caller's access to this collection is authorized upstream (the
  // controller uses `getAccessibleCollection` for shared reads and
  // `getCollectionById` for owner-only paths). We just need to confirm
  // the collection exists — if it doesn't, fall through with an empty
  // result so we don't leak existence.
  const collection = await getCollectionById(collectionId, userId)
  if (!collection) {
    return []
  }

  const bookmarkLinks = await db
    .select({ bookmarkId: bookmarksCollections.bookmarkId })
    .from(bookmarksCollections)
    .where(eq(bookmarksCollections.collectionId, collectionId))

  if (bookmarkLinks.length === 0) {
    return []
  }

  const bookmarkIds = bookmarkLinks.map((link) => link.bookmarkId)

  // No per-user filter here: access control lives at the collection
  // boundary, and bookmark rows added by editors on shared collections
  // carry the editor's user_id. Filtering by userId would hide those
  // rows from the owner's view. The pivot table already scopes the
  // query to this collection's bookmarks only.
  const bookmarks = await db
    .select(bookmarkSelectFields)
    .from(bookmarksSchema)
    .where(inArray(bookmarksSchema.id, bookmarkIds))

  return bookmarks
}

// ===== Collection key rotation (revoke-on-e2ee) =====
