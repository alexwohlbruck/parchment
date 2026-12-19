import type { FederationResult } from '../../types/federation.types'
import { and, eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { friendships, type Friendship } from '../../schema/friendships.schema'
import {
  resolveHandle,
  isLocalHandle,
  sendFederationMessage,
  getServerDomain,
} from '../federation/federation.service'
import { getUserHandle } from '../user/user.service'
import { parseHandle } from '../../lib/federation/handle'
import { generateId } from '../../lib/id'
import { emit } from '../realtime/emit'
import { pendingRevocations } from '../../schema/pending-revocations.schema'
import { onRequestSharers } from '../location/location-settings.service'
import {
  ClientEnvelope,
  buildFriendMessage,
} from './friend-invitations.service'

/**
 * Get all friends for a user
 * For local friends, we join with the users table to get fresh name/picture.
 * For remote friends, we use the cached values (refreshed via /sync-keys).
 */
export type FriendListEntry = Friendship & {
  /** They share with the caller but only when asked, so they're never on the caller's map. */
  locationOnRequest: boolean
}

export async function getFriends(userId: string): Promise<FriendListEntry[]> {
  const serverDomain = getServerDomain()

  const allFriendships = await db
    .select()
    .from(friendships)
    .where(
      and(eq(friendships.userId, userId), eq(friendships.status, 'accepted')),
    )

  // For local friends, fetch fresh user data
  const result: Friendship[] = []
  const localIds = new Map<string, string>()

  for (const friendship of allFriendships) {
    const parsed = parseHandle(friendship.friendHandle)

    // For local friends, refresh name + picture straight from the users
    // table — both are cleartext now (see SECURITY.md).
    if (parsed && parsed.domain === serverDomain) {
      const [localUser] = await db
        .select({
          id: users.id,
          firstName: users.firstName,
          lastName: users.lastName,
          picture: users.picture,
        })
        .from(users)
        .where(eq(users.alias, parsed.alias))
        .limit(1)

      if (localUser) {
        const displayName =
          localUser.firstName && localUser.lastName
            ? `${localUser.firstName} ${localUser.lastName}`
            : localUser.firstName || parsed.alias

        localIds.set(friendship.friendHandle, localUser.id)
        result.push({
          ...friendship,
          friendName: displayName,
          friendPicture: localUser.picture,
        })
        continue
      }
    }

    result.push(friendship)
  }

  const viewerHandle = await getUserHandle(userId)
  const onRequest = viewerHandle
    ? await onRequestSharers(viewerHandle, [...localIds.values()])
    : new Set<string>()
  return result.map((friend) => {
    const id = localIds.get(friend.friendHandle)
    return { ...friend, locationOnRequest: !!id && onRequest.has(id) }
  })
}

/**
 * Remove a friend (bidirectional)
 * When user A removes user B:
 * - Both sides' friendship records are deleted.
 * - Location-sharing state is torn down on both ends.
 * - If the friend is remote, a signed RELATIONSHIP_REVOKE message is sent to
 *   their home server so it can drop cached keys, pins, and any queued state.
 *
 * @param revoke - The client-signed v2 RELATIONSHIP_REVOKE envelope. Without
 *   it, or if delivery fails, the peer is queued in pending_revocations.
 */
export async function removeFriend(
  userId: string,
  friendHandle: string,
  revoke?: ClientEnvelope & { signature: string },
): Promise<FederationResult> {
  const friendship = await db
    .select()
    .from(friendships)
    .where(
      friendshipOf(userId, friendHandle),
    )
    .limit(1)

  if (!friendship[0]) {
    return { success: false, error: 'Friendship not found' }
  }

  const myHandle = await getUserHandle(userId)
  const friendUserId =
    myHandle && isLocalHandle(friendHandle)
      ? await findLocalUserIdByHandle(friendHandle)
      : null

  await db.transaction(async (tx) => {
    await tx
      .delete(friendships)
      .where(
        friendshipOf(userId, friendHandle),
      )
    if (friendUserId && myHandle) {
      await tx
        .delete(friendships)
        .where(
          friendshipOf(friendUserId, myHandle),
        )
    }
  })

  if (friendUserId && myHandle) {
    await cleanupLocationSharingForFriend(friendUserId, myHandle)
  } else if (myHandle && !isLocalHandle(friendHandle)) {
    const delivered =
      !!revoke &&
      (await sendFederationMessage(
        friendHandle,
        buildFriendMessage('RELATIONSHIP_REVOKE', myHandle, friendHandle, revoke.signature, revoke),
      ))
    if (!delivered) {
      await db
        .insert(pendingRevocations)
        .values({ id: generateId(), userId, peerHandle: friendHandle })
        .onConflictDoNothing()
    }
  }

  await cleanupLocationSharingForFriend(userId, friendHandle)

  await emit.friendship(
    'friendship:removed',
    { userId, friendHandle },
    userId,
    { handle: friendHandle },
  )

  return { success: true }
}

/**
 * Helper to clean up all location sharing data for a friend relationship
 */
export async function cleanupLocationSharingForFriend(
  userId: string,
  friendHandle: string,
): Promise<void> {
  // Import here to avoid circular dependency
  const { disableLocationSharing } = await import('../location/location-e2ee.service')

  try {
    await disableLocationSharing(userId, friendHandle)
  } catch {
    // Silently ignore if no config exists
  }
}

/**
 * Update a friend's cached public keys
 * Used when keys are refreshed from the remote server
 */
export async function updateFriendKeys(
  userId: string,
  friendHandle: string,
  data: {
    signingKey?: string | null
    encryptionKey?: string | null
    name?: string | null
    picture?: string | null
  },
): Promise<boolean> {
  const result = await db
    .update(friendships)
    .set({
      friendSigningKey: data.signingKey,
      friendEncryptionKey: data.encryptionKey,
      friendName: data.name,
      friendPicture: data.picture,
    })
    .where(
      friendshipOf(userId, friendHandle),
    )
    .returning()

  return result.length > 0
}

/**
 * Sync friend keys and profile info from their servers
 * Resolves each friend's current public keys and profile, updating if changed
 */
export async function syncFriendKeys(
  userId: string,
): Promise<Array<{ handle: string; updated: boolean; error?: string }>> {
  const friends = await getFriends(userId)
  const results: Array<{ handle: string; updated: boolean; error?: string }> =
    []

  for (const friend of friends) {
    try {
      // Resolve the friend's current public keys and profile
      const userInfo = await resolveHandle(friend.friendHandle)

      if (!userInfo) {
        results.push({
          handle: friend.friendHandle,
          updated: false,
          error: 'User not found',
        })
        continue
      }

      // Check if anything has changed (keys or profile)
      const keysChanged =
        userInfo.signingKey !== friend.friendSigningKey ||
        userInfo.encryptionKey !== friend.friendEncryptionKey

      const profileChanged =
        userInfo.name !== friend.friendName ||
        userInfo.picture !== friend.friendPicture

      if (keysChanged || profileChanged) {
        await updateFriendKeys(userId, friend.friendHandle, {
          signingKey: userInfo.signingKey,
          encryptionKey: userInfo.encryptionKey,
          name: userInfo.name,
          picture: userInfo.picture,
        })
        results.push({ handle: friend.friendHandle, updated: true })
      } else {
        results.push({ handle: friend.friendHandle, updated: false })
      }
    } catch (err) {
      results.push({
        handle: friend.friendHandle,
        updated: false,
        error: err instanceof Error ? err.message : 'Unknown error',
      })
    }
  }

  return results
}

export function friendshipOf(userId: string, friendHandle: string) {
  return and(
    eq(friendships.userId, userId),
    eq(friendships.friendHandle, friendHandle),
  )
}

export async function findLocalUserIdByAlias(alias: string): Promise<string | null> {
  const [row] = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(users.alias, alias))
    .limit(1)
  return row?.id ?? null
}

export async function findLocalUserIdByHandle(handle: string): Promise<string | null> {
  const parsed = parseHandle(handle)
  if (!parsed) return null
  return findLocalUserIdByAlias(parsed.alias)
}

/** Which of `handles` the user is friends with. */
export async function acceptedFriendHandles(
  userId: string,
  handles: string[],
): Promise<Set<string>> {
  if (handles.length === 0) return new Set()
  const rows = await db
    .select({ handle: friendships.friendHandle })
    .from(friendships)
    .where(
      and(
        eq(friendships.userId, userId),
        inArray(friendships.friendHandle, handles),
        eq(friendships.status, 'accepted'),
      ),
    )
  return new Set(rows.map((row) => row.handle))
}

/**
 * Check if a user is friends with the given handle
 */
export async function isFriend(
  userId: string,
  friendHandle: string,
): Promise<boolean> {
  const friendship = await db
    .select()
    .from(friendships)
    .where(
      and(
        eq(friendships.userId, userId),
        eq(friendships.friendHandle, friendHandle),
        eq(friendships.status, 'accepted'),
      ),
    )
    .limit(1)

  return !!friendship[0]
}
