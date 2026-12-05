import { db } from '../../db'
import { collections, bookmarksCollections } from '../../schema/library.schema'
import { and, eq } from 'drizzle-orm'
import { emit } from '../realtime/emit'
import type { Bookmark, PublicCollectionView, PublicLink } from '../../types/library.types'
import { toPublicBookmark, toPublicCollection } from '../../lib/library/public-collection'
import { bookmarks as bookmarksSchema } from '../../schema/library.schema'
import { inArray } from 'drizzle-orm'
import { newPublicLinkToken } from './public-link-token'
import { PublicLinkNotAllowedOnE2eeError } from './collection.errors'
import { bookmarkSelectFields, getCollectionById } from './collections.service'

/**
 * Mint a public-link token on a collection. Owner-only, server-key only.
 *
 * If a token already exists, returns the existing one (idempotent). Use
 * `revokePublicLink` + `createPublicLink` to rotate.
 */
export async function createPublicLink(
  collectionId: string,
  userId: string,
): Promise<PublicLink | null> {
  const collection = await getCollectionById(collectionId, userId)
  if (!collection) return null
  if (collection.scheme !== 'server-key') {
    throw new PublicLinkNotAllowedOnE2eeError()
  }
  if (collection.publicToken) {
    return {
      publicToken: collection.publicToken,
      publicRole: 'viewer',
    }
  }

  // 32 random bytes → base64url (no padding). Plenty of entropy; unguessable.
  const token = newPublicLinkToken()

  const [updated] = await db
    .update(collections)
    .set({
      publicToken: token,
      publicRole: 'viewer',
      updatedAt: new Date(),
    })
    .where(and(eq(collections.id, collectionId), eq(collections.userId, userId)))
    .returning()
  if (!updated) return null

  // Public-link changes fan out to the owner only (anonymous viewers are
  // stateless and refetch). This keeps their other open tabs in sync.
  await emit.publicLink(
    'collection:public-link-changed',
    updated,
    collectionId,
  )

  return { publicToken: token, publicRole: 'viewer' }
}

/**
 * Revoke the public-link token on a collection. Owner-only.
 *
 * After revoke, the old token resolves to 404. No rotation — revoke then
 * mint anew if a new token is needed.
 */
export async function revokePublicLink(
  collectionId: string,
  userId: string,
): Promise<boolean> {
  const [updated] = await db
    .update(collections)
    .set({
      publicToken: null,
      publicRole: null,
      updatedAt: new Date(),
    })
    .where(and(eq(collections.id, collectionId), eq(collections.userId, userId)))
    .returning()
  if (updated) {
    await emit.publicLink(
      'collection:public-link-changed',
      updated,
      collectionId,
    )
  }
  return !!updated
}

/**
 * Resolve a public-link token to its collection + bookmarks. Called by the
 * unauthenticated `GET /public/collections/:token` endpoint.
 *
 * Returns null when the token doesn't match (revoked, never existed, or
 * the collection switched to user-e2ee and had its token cleared). Caller
 * translates null to 404.
 */
export async function getPublicCollectionByToken(
  token: string,
): Promise<PublicCollectionView | null> {
  const [collection] = await db
    .select()
    .from(collections)
    .where(eq(collections.publicToken, token))
    .limit(1)
  if (!collection) return null

  // Defense in depth — the scheme guard is also on the mint path, but if
  // a future migration flips scheme without clearing the token, we still
  // refuse to serve.
  if (collection.scheme !== 'server-key') return null

  const bookmarkLinks = await db
    .select({ bookmarkId: bookmarksCollections.bookmarkId })
    .from(bookmarksCollections)
    .where(eq(bookmarksCollections.collectionId, collection.id))

  const bookmarkIds = bookmarkLinks.map((link) => link.bookmarkId)
  const bookmarks = bookmarkIds.length
    ? await db
        .select(bookmarkSelectFields)
        .from(bookmarksSchema)
        .where(inArray(bookmarksSchema.id, bookmarkIds))
    : []

  return {
    collection: toPublicCollection(collection),
    bookmarks: (bookmarks as Bookmark[]).map(toPublicBookmark),
  }
}
