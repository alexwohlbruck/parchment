import { and, eq, exists, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { shares, incomingShares } from '../../schema/shares.schema'
import { collections } from '../../schema/library.schema'

/**
 * An incoming_shares row grants access to a local collection only when it
 * mirrors an outgoing share that the collection's owner made to this user.
 * Rows a remote peer delivered describe resources on that peer.
 */
export function grantsLocalAccess() {
  return and(
    inArray(incomingShares.status, ['accepted', 'pending']),
    exists(
      db
        .select({ id: shares.id })
        .from(shares)
        .innerJoin(
          collections,
          and(
            eq(collections.id, shares.resourceId),
            eq(collections.userId, shares.userId),
          ),
        )
        .where(
          and(
            eq(shares.id, incomingShares.shareId),
            eq(shares.recipientUserId, incomingShares.userId),
            eq(shares.resourceType, incomingShares.resourceType),
            eq(shares.resourceId, incomingShares.resourceId),
          ),
        ),
    ),
  )
}

/**
 * The effective role a user has on a collection. Owners always get
 * `'owner'` regardless of any explicit share row. Non-members return null.
 */
export type EffectiveRole = 'owner' | 'editor' | 'viewer'

/**
 * Resolve a user's effective role on a given collection.
 *
 * Checks ownership first (always wins), then looks for an `accepted`
 * incoming_shares row. Returns null if the user has no access at all.
 *
 * Used by controllers that need to decide whether to allow a write, or
 * to compute the right set of write-enabled UI elements on the client.
 */
export async function getEffectiveRoleOnCollection(
  userId: string,
  collectionId: string,
): Promise<EffectiveRole | null> {
  const [collection] = await db
    .select()
    .from(collections)
    .where(eq(collections.id, collectionId))
    .limit(1)
  if (!collection) return null

  if (collection.userId === userId) return 'owner'

  // Recipient side: look up the incoming share. Accept both 'accepted' and
  // 'pending' statuses so the share grants read/write as soon as the
  // sender creates it — v1 has no explicit accept UI. Rejected rows don't
  // count. If the recipient later rejects it they lose access.
  const [share] = await db
    .select()
    .from(incomingShares)
    .where(
      and(
        eq(incomingShares.userId, userId),
        eq(incomingShares.resourceType, 'collection'),
        eq(incomingShares.resourceId, collectionId),
        grantsLocalAccess(),
      ),
    )
    .limit(1)
  if (!share) return null

  return share.role === 'editor' ? 'editor' : 'viewer'
}

/** The subset of `collectionIds` the user owns or holds an editor share on. */
export async function writableCollectionIds(
  userId: string,
  collectionIds: string[],
): Promise<string[]> {
  if (collectionIds.length === 0) return []
  const [owned, edited] = await Promise.all([
    db
      .select({ id: collections.id })
      .from(collections)
      .where(and(inArray(collections.id, collectionIds), eq(collections.userId, userId))),
    db
      .select({ id: incomingShares.resourceId })
      .from(incomingShares)
      .where(
        and(
          eq(incomingShares.userId, userId),
          eq(incomingShares.resourceType, 'collection'),
          inArray(incomingShares.resourceId, collectionIds),
          eq(incomingShares.role, 'editor'),
          grantsLocalAccess(),
        ),
      ),
  ])
  const writable = new Set([...owned, ...edited].map((row) => row.id))
  return collectionIds.filter((id) => writable.has(id))
}

/**
 * Thrown by `requireWriteAccessToCollection` when the caller is a viewer
 * or has no role. Controllers catch this and turn it into a 403.
 */
export class InsufficientRoleError extends Error {
  constructor(public readonly effectiveRole: EffectiveRole | null) {
    super('Insufficient role for write operation on this collection')
    this.name = 'InsufficientRoleError'
  }
}

/**
 * Thrown when the collection doesn't exist or the caller has zero access.
 * Mapped to 404 so we don't leak existence to unauthorized users.
 */
export class CollectionAccessDeniedError extends Error {
  constructor() {
    super('Collection not found')
    this.name = 'CollectionAccessDeniedError'
  }
}

/**
 * Guard that every write-path endpoint on a collection should call. Owners
 * always pass. Editors pass. Viewers throw `InsufficientRoleError` (→ 403).
 * Users with no role throw `CollectionAccessDeniedError` (→ 404, so the
 * collection's existence isn't disclosed).
 */
export async function requireWriteAccessToCollection(
  userId: string,
  collectionId: string,
): Promise<EffectiveRole> {
  const role = await getEffectiveRoleOnCollection(userId, collectionId)
  if (role === null) throw new CollectionAccessDeniedError()
  if (role === 'viewer') throw new InsufficientRoleError(role)
  return role
}

/**
 * Can this user create a new share on this collection?
 *
 * Owner can always share. Editors can share only when the collection's
 * resharingPolicy is `editors-can-share`. Viewers can never share.
 */
export async function canShareCollection(
  userId: string,
  collectionId: string,
): Promise<{ allowed: boolean; asRole: EffectiveRole | null }> {
  const [collection] = await db
    .select()
    .from(collections)
    .where(eq(collections.id, collectionId))
    .limit(1)
  if (!collection) return { allowed: false, asRole: null }

  const role = await getEffectiveRoleOnCollection(userId, collectionId)
  if (role === 'owner') return { allowed: true, asRole: 'owner' }
  if (role === 'editor' && collection.resharingPolicy === 'editors-can-share') {
    return { allowed: true, asRole: 'editor' }
  }
  return { allowed: false, asRole: role }
}
