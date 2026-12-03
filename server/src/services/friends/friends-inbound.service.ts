import type { FederationResult } from '../../types/federation.types'
import type { RemoteUserInfo } from '../../types/federation.types'
import { and, eq } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { friendships } from '../../schema/friendships.schema'
import { friendInvitations } from '../../schema/friend-invitations.schema'
import { parseHandle } from '../../lib/federation/handle'
import { generateId } from '../../lib/id'
import { shares, incomingShares } from '../../schema/shares.schema'
import { invitationExpiry } from './friend-invitations.service'
import {
  cleanupLocationSharingForFriend,
  isFriend,
} from './friendships.service'

/**
 * Handle an inbound RELATIONSHIP_REVOKE from a remote peer.
 *
 * Tears down every cached row that references the revoking peer: the
 * friendship record, any pending friend invitations either direction,
 * location-sharing state, AND any collection shares that went through
 * them (outgoing ones we issued TO them, plus incoming ones they issued
 * TO us). The share rows carry ECIES envelopes bound to the peer's old
 * long-term X25519 key — once they've revoked (typically because they
 * reset their E2EE identity), those envelopes are permanently
 * undecryptable, so keeping the rows around just clutters the library
 * with ghost items.
 *
 * Same-handle scrub is deliberate: a sender who resets and picks the
 * same alias will re-add the friend and re-share fresh content under
 * the new keys; stale pre-reset rows should not interfere with that.
 */
export async function handleIncomingRelationshipRevoke(
  fromHandle: string,
  toHandle: string,
): Promise<FederationResult> {
  const parsed = parseHandle(toHandle)
  if (!parsed) {
    return { success: false, error: 'Invalid recipient handle' }
  }

  const localUser = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(users.alias, parsed.alias))
    .limit(1)

  if (!localUser[0]) {
    // Nothing to revoke on our side.
    return { success: true }
  }

  await db
    .delete(friendships)
    .where(
      and(
        eq(friendships.userId, localUser[0].id),
        eq(friendships.friendHandle, fromHandle),
      ),
    )

  // Drop any pending invitations between these handles — either direction,
  // since a reset + re-invite shouldn't be blocked by leftover rows from
  // the previous identity.
  await db
    .delete(friendInvitations)
    .where(
      and(
        eq(friendInvitations.localUserId, localUser[0].id),
        eq(friendInvitations.fromHandle, fromHandle),
      ),
    )
  await db
    .delete(friendInvitations)
    .where(
      and(
        eq(friendInvitations.localUserId, localUser[0].id),
        eq(friendInvitations.toHandle, fromHandle),
      ),
    )

  // Collection-share cleanup on BOTH sides of the pivot:
  //   - `shares` rows where WE sent something to the revoking peer.
  //   - `incomingShares` rows where the revoking peer sent something to us.
  // The ECIES envelopes on both are tied to the peer's pre-revoke X25519
  // keypair; they're cryptographically dead now.
  await db
    .delete(shares)
    .where(
      and(
        eq(shares.userId, localUser[0].id),
        eq(shares.recipientHandle, fromHandle),
      ),
    )
  await db
    .delete(incomingShares)
    .where(
      and(
        eq(incomingShares.userId, localUser[0].id),
        eq(incomingShares.senderHandle, fromHandle),
      ),
    )

  await cleanupLocationSharingForFriend(localUser[0].id, fromHandle)

  return { success: true }
}

/**
 * Handle incoming friend invitation from a remote server
 */
export async function handleIncomingFriendInvite(
  fromHandle: string,
  toHandle: string,
  senderInfo: RemoteUserInfo,
  signature: string,
): Promise<FederationResult> {
  const parsed = parseHandle(toHandle)
  if (!parsed) return { success: false, error: 'Invalid recipient handle' }

  // Find local user
  const localUser = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(users.alias, parsed.alias))
    .limit(1)

  if (!localUser[0]) {
    return { success: false, error: 'Recipient not found' }
  }

  // Check for existing invitation from this sender to this recipient
  const existing = await db
    .select()
    .from(friendInvitations)
    .where(
      and(
        eq(friendInvitations.fromHandle, fromHandle),
        eq(friendInvitations.toHandle, toHandle),
      ),
    )
    .limit(1)

  if (existing[0] && existing[0].status === 'pending') {
    return { success: false, error: 'Invitation already exists' }
  }

  // Create incoming invitation
  await db.insert(friendInvitations).values({
    id: generateId(),
    fromHandle,
    toHandle,
    localUserId: localUser[0].id,
    direction: 'incoming',
    status: 'pending',
    originServer: parseHandle(fromHandle)?.domain || '',
    expiresAt: invitationExpiry(),
    signature,
  })

  return { success: true }
}

/**
 * Handle friend acceptance from a remote server
 */
export async function handleIncomingFriendAccept(
  fromHandle: string,
  toHandle: string,
  senderInfo: RemoteUserInfo,
): Promise<FederationResult> {
  const parsed = parseHandle(toHandle)
  if (!parsed) return { success: false, error: 'Invalid recipient handle' }

  const localUser = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(users.alias, parsed.alias))
    .limit(1)

  if (!localUser[0]) {
    return { success: false, error: 'Local user not found' }
  }

  const deleted = await db
    .delete(friendInvitations)
    .where(
      and(
        eq(friendInvitations.localUserId, localUser[0].id),
        eq(friendInvitations.fromHandle, toHandle),
        eq(friendInvitations.toHandle, fromHandle),
        eq(friendInvitations.direction, 'outgoing'),
        eq(friendInvitations.status, 'pending'),
      ),
    )
    .returning({ id: friendInvitations.id })

  if (deleted.length === 0) {
    return { success: false, error: 'Original invitation not found' }
  }

  if (await isFriend(localUser[0].id, fromHandle)) {
    return { success: true }
  }

  await db
    .insert(friendships)
    .values({
      id: generateId(),
      userId: localUser[0].id,
      friendHandle: fromHandle,
      friendSigningKey: senderInfo.signingKey,
      friendEncryptionKey: senderInfo.encryptionKey,
      friendName: senderInfo.name || null,
      friendPicture: senderInfo.picture || null,
      status: 'accepted',
      establishedAt: new Date(),
    })
    .onConflictDoNothing()

  return { success: true }
}

/**
 * Handle friend rejection from a remote server
 */
export async function handleIncomingFriendReject(
  fromHandle: string,
  toHandle: string,
): Promise<FederationResult> {
  const deleted = await db
    .delete(friendInvitations)
    .where(
      and(
        eq(friendInvitations.fromHandle, toHandle),
        eq(friendInvitations.toHandle, fromHandle),
        eq(friendInvitations.direction, 'outgoing'),
        eq(friendInvitations.status, 'pending'),
      ),
    )
    .returning({ id: friendInvitations.id })

  if (deleted.length === 0) {
    return { success: false, error: 'Invitation not found' }
  }

  return { success: true }
}
