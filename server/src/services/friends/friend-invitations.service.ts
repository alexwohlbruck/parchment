import type { FederationResult } from '../../types/federation.types'
import { and, eq, gt, isNull, lte, min, or } from 'drizzle-orm'
import { db } from '../../db'
import { friendships } from '../../schema/friendships.schema'
import {
  friendInvitations,
  type FriendInvitation,
  type InvitationDirection,
  type InvitationStatus,
} from '../../schema/friend-invitations.schema'
import {
  resolveHandle,
  isLocalHandle,
  sendFederationMessage,
  getServerDomain,
} from '../federation/federation.service'
import { type FederationMessage } from '../../types/federation.types'
import { getUserHandle, getUserIdentity } from '../user/user.service'
import { parseHandle } from '../../lib/federation/handle'
import { generateId } from '../../lib/id'
import { emit } from '../realtime/emit'
import { handleNotBlockedBy } from '../moderation/moderation.service'
import { findLocalUserIdByAlias, findLocalUserIdByHandle, friendshipOf } from './friendships.service'
import { dueSweep } from '../system/due-sweep.service'

/** The nonce and timestamp a client signed into a v2 federation envelope. */
export interface ClientEnvelope {
  nonce: string
  timestamp: string
}

export function buildFriendMessage(
  messageType: FederationMessage['message_type'],
  from: string,
  to: string,
  signature: string,
  envelope: ClientEnvelope,
): FederationMessage {
  return {
    protocol_version: 2,
    message_type: messageType,
    message_version: 1,
    nonce: envelope.nonce,
    timestamp: envelope.timestamp,
    from,
    to,
    signature,
    payload: {},
  }
}

// Type for remote user info (used by federation handlers)
const INVITATION_TTL_MS = 30 * 24 * 60 * 60 * 1000

export function invitationExpiry(): Date {
  return new Date(Date.now() + INVITATION_TTL_MS)
}

function notExpired() {
  return or(
    isNull(friendInvitations.expiresAt),
    gt(friendInvitations.expiresAt, new Date()),
  )
}

/** Removes the expired invitations between two handles, so a fresh invite can replace them. */
export async function dropExpiredInvitations(fromHandle: string, toHandle: string) {
  await db
    .delete(friendInvitations)
    .where(
      and(
        eq(friendInvitations.fromHandle, fromHandle),
        eq(friendInvitations.toHandle, toHandle),
        lte(friendInvitations.expiresAt, new Date()),
      ),
    )
}

export async function sweepExpiredInvitations(now = new Date()): Promise<number> {
  const removed = await db
    .delete(friendInvitations)
    .where(lte(friendInvitations.expiresAt, now))
    .returning({ id: friendInvitations.id })
  return removed.length
}

async function nextInvitationExpiry(): Promise<Date | null> {
  const [row] = await db.select({ next: min(friendInvitations.expiresAt) }).from(friendInvitations)
  return row?.next ?? null
}

const invitationSweep = dueSweep({
  name: 'Friend invitation sweep',
  run: async (now) => {
    await sweepExpiredInvitations(now)
    return nextInvitationExpiry()
  },
})

export function startInvitationSweep() {
  if (process.env.NODE_ENV === 'test') return
  invitationSweep.start()
}

export async function sendFriendInvitation(
  fromUserId: string,
  toHandle: string,
  signature: string,
  envelope?: ClientEnvelope,
): Promise<{
  success: boolean
  invitation?: FriendInvitation
  error?: string
}> {
  // Get sender's handle
  const fromHandle = await getUserHandle(fromUserId)
  if (!fromHandle) {
    return {
      success: false,
      error: 'You must set an alias before sending friend invitations',
    }
  }

  // Cannot friend yourself
  if (fromHandle === toHandle) {
    return {
      success: false,
      error: 'You cannot send a friend invitation to yourself',
    }
  }

  // Check if already friends
  const existingFriendship = await db
    .select()
    .from(friendships)
    .where(
      friendshipOf(fromUserId, toHandle),
    )
    .limit(1)

  if (existingFriendship[0]) {
    return { success: false, error: 'You are already friends with this user' }
  }

  await dropExpiredInvitations(fromHandle, toHandle)

  // Check for existing pending invitation
  const existingInvitation = await db
    .select()
    .from(friendInvitations)
    .where(
      and(
        eq(friendInvitations.fromHandle, fromHandle),
        eq(friendInvitations.toHandle, toHandle),
        eq(friendInvitations.status, 'pending'),
        notExpired(),
      ),
    )
    .limit(1)

  if (existingInvitation[0]) {
    return { success: false, error: 'Invitation already sent' }
  }

  // Resolve recipient
  const recipient = await resolveHandle(toHandle)
  if (!recipient) {
    return { success: false, error: 'Could not find user' }
  }

  const invitationId = generateId()

  if (isLocalHandle(toHandle)) {
    // Local invitation
    const parsed = parseHandle(toHandle)
    if (!parsed) return { success: false, error: 'Invalid handle' }

    const localRecipientId = await findLocalUserIdByAlias(parsed.alias)

    if (!localRecipientId) {
      return { success: false, error: 'User not found' }
    }

    // Create outgoing invitation for sender
    const outgoingInvitation = await db
      .insert(friendInvitations)
      .values({
        id: invitationId,
        fromHandle,
        toHandle,
        localUserId: fromUserId,
        direction: 'outgoing',
        status: 'pending',
        originServer: getServerDomain(),
        expiresAt: invitationExpiry(),
        signature,
      })
      .returning()

    // Create incoming invitation for recipient
    await db.insert(friendInvitations).values({
      id: generateId(),
      fromHandle,
      toHandle,
      localUserId: localRecipientId,
      direction: 'incoming',
      status: 'pending',
      originServer: getServerDomain(),
      expiresAt: invitationExpiry(),
      signature,
    })

    // Both users should see the new pending invitation immediately.
    await emit.friendship(
      'friend-invitation:created',
      outgoingInvitation[0],
      fromUserId,
      { userId: localRecipientId },
    )

    return { success: true, invitation: outgoingInvitation[0] }
  } else {
    if (!envelope) {
      return { success: false, error: 'Remote invitations need a signed envelope' }
    }
    const message = buildFriendMessage(
      'FRIEND_INVITE',
      fromHandle,
      toHandle,
      signature,
      envelope,
    )

    const sent = await sendFederationMessage(toHandle, message)
    if (!sent) {
      return {
        success: false,
        error: 'Failed to send invitation to remote server',
      }
    }

    // Create local record of outgoing invitation
    const invitation = await db
      .insert(friendInvitations)
      .values({
        id: invitationId,
        fromHandle,
        toHandle,
        localUserId: fromUserId,
        direction: 'outgoing',
        status: 'pending',
        originServer: getServerDomain(),
        expiresAt: invitationExpiry(),
        signature,
      })
      .returning()

    // Only the sender sees the new outgoing-invitation row on our server;
    // the remote side stores its own copy when federation delivers.
    await emit.friendship(
      'friend-invitation:created',
      invitation[0],
      fromUserId,
      { handle: toHandle },
    )

    return { success: true, invitation: invitation[0] }
  }
}

export async function acceptFriendInvitation(
  userId: string,
  invitationId: string,
  signature: string,
  envelope?: ClientEnvelope,
): Promise<FederationResult> {
  const invitation = await db
    .select()
    .from(friendInvitations)
    .where(
      and(
        eq(friendInvitations.id, invitationId),
        eq(friendInvitations.localUserId, userId),
        eq(friendInvitations.direction, 'incoming'),
        eq(friendInvitations.status, 'pending'),
        notExpired(),
      ),
    )
    .limit(1)

  if (!invitation[0]) {
    return { success: false, error: 'Invitation not found' }
  }

  const inv = invitation[0]

  // Resolve sender to get their keys
  const sender = await resolveHandle(inv.fromHandle)
  if (!sender) {
    return { success: false, error: 'Could not resolve sender' }
  }

  // Get acceptor's handle
  const myHandle = await getUserHandle(userId)
  if (!myHandle) {
    return {
      success: false,
      error: 'You must set an alias before accepting invitations',
    }
  }

  const localSenderId = isLocalHandle(inv.fromHandle)
    ? await findLocalUserIdByHandle(inv.fromHandle)
    : null
  const acceptorInfo = localSenderId ? await getUserIdentity(userId) : null

  const claimed = await db.transaction(async (tx) => {
    const [claim] = await tx
      .delete(friendInvitations)
      .where(
        and(
          eq(friendInvitations.id, invitationId),
          eq(friendInvitations.status, 'pending'),
        ),
      )
      .returning({ id: friendInvitations.id })
    if (!claim) return false

    await deletePendingInvitationsBetween(tx, userId, myHandle, inv.fromHandle)
    await tx
      .insert(friendships)
      .values({
        id: generateId(),
        userId,
        friendHandle: inv.fromHandle,
        friendSigningKey: sender.signingKey,
        friendEncryptionKey: sender.encryptionKey,
        status: 'accepted',
        establishedAt: new Date(),
      })
      .onConflictDoNothing()

    if (localSenderId) {
      await deletePendingInvitationsBetween(
        tx,
        localSenderId,
        inv.fromHandle,
        myHandle,
      )
      await tx
        .insert(friendships)
        .values({
          id: generateId(),
          userId: localSenderId,
          friendHandle: myHandle,
          friendSigningKey: acceptorInfo?.signingKey || null,
          friendEncryptionKey: acceptorInfo?.encryptionKey || null,
          status: 'accepted',
          establishedAt: new Date(),
        })
        .onConflictDoNothing()
    }
    return true
  })

  if (!claimed) {
    return { success: false, error: 'Invitation not found' }
  }

  if (!isLocalHandle(inv.fromHandle) && envelope) {
    await sendFederationMessage(
      inv.fromHandle,
      buildFriendMessage('FRIEND_ACCEPT', myHandle, inv.fromHandle, signature, envelope),
    )
  }

  // Tell both sides the friendship now exists. Partner may be local (we
  // looked them up above) or remote (federation).
  await emit.friendship(
    'friendship:created',
    { fromHandle: inv.fromHandle, toHandle: myHandle },
    userId,
    { handle: inv.fromHandle },
  )

  return { success: true }
}

export async function rejectFriendInvitation(
  userId: string,
  invitationId: string,
  signature?: string,
  envelope?: ClientEnvelope,
): Promise<FederationResult> {
  const invitation = await db
    .select()
    .from(friendInvitations)
    .where(
      and(
        eq(friendInvitations.id, invitationId),
        eq(friendInvitations.localUserId, userId),
        eq(friendInvitations.direction, 'incoming'),
        eq(friendInvitations.status, 'pending'),
        notExpired(),
      ),
    )
    .limit(1)

  if (!invitation[0]) {
    return { success: false, error: 'Invitation not found' }
  }

  const inv = invitation[0]

  // Delete the invitation
  await db
    .delete(friendInvitations)
    .where(eq(friendInvitations.id, invitationId))

  // If sender is local, delete their invitation too
  if (isLocalHandle(inv.fromHandle)) {
    await db
      .delete(friendInvitations)
      .where(
        and(
          eq(friendInvitations.fromHandle, inv.fromHandle),
          eq(friendInvitations.toHandle, inv.toHandle),
          eq(friendInvitations.direction, 'outgoing'),
        ),
      )
  } else if (signature && envelope) {
    const myHandle = await getUserHandle(userId)
    if (myHandle) {
      await sendFederationMessage(
        inv.fromHandle,
        buildFriendMessage('FRIEND_REJECT', myHandle, inv.fromHandle, signature, envelope),
      )
    }
  }

  await emit.friendship(
    'friend-invitation:rejected',
    { id: invitationId, fromHandle: inv.fromHandle, toHandle: inv.toHandle },
    userId,
    { handle: inv.fromHandle },
  )

  return { success: true }
}

/**
 * Cancel an outgoing invitation
 */
export async function cancelFriendInvitation(
  userId: string,
  invitationId: string,
): Promise<FederationResult> {
  const invitation = await db
    .select()
    .from(friendInvitations)
    .where(
      and(
        eq(friendInvitations.id, invitationId),
        eq(friendInvitations.localUserId, userId),
        eq(friendInvitations.direction, 'outgoing'),
        eq(friendInvitations.status, 'pending'),
      ),
    )
    .limit(1)

  if (!invitation[0]) {
    return { success: false, error: 'Invitation not found' }
  }

  const inv = invitation[0]

  // Delete the outgoing invitation
  await db
    .delete(friendInvitations)
    .where(eq(friendInvitations.id, invitationId))

  // If recipient is local, delete their incoming invitation too
  if (isLocalHandle(inv.toHandle)) {
    await db
      .delete(friendInvitations)
      .where(
        and(
          eq(friendInvitations.fromHandle, inv.fromHandle),
          eq(friendInvitations.toHandle, inv.toHandle),
          eq(friendInvitations.direction, 'incoming'),
        ),
      )
  }

  await emit.friendship(
    'friend-invitation:cancelled',
    { id: invitationId, fromHandle: inv.fromHandle, toHandle: inv.toHandle },
    userId,
    { handle: inv.toHandle },
  )

  return { success: true }
}

/**
 * Get pending invitations for a user
 */
export async function getInvitations(
  userId: string,
  direction?: InvitationDirection,
): Promise<FriendInvitation[]> {
  const conditions = [
    eq(friendInvitations.localUserId, userId),
    eq(friendInvitations.status, 'pending'),
    notExpired(),
    handleNotBlockedBy(userId, friendInvitations.fromHandle),
  ]

  if (direction) {
    conditions.push(eq(friendInvitations.direction, direction))
  }

  return db
    .select()
    .from(friendInvitations)
    .where(and(...conditions))
}

type DbOrTx = Pick<typeof db, 'delete'>

/**
 * Drop every pending invitation, in either direction, that `userId` holds
 * between their own handle and `otherHandle`.
 */
async function deletePendingInvitationsBetween(
  tx: DbOrTx,
  userId: string,
  ownHandle: string,
  otherHandle: string,
): Promise<void> {
  await tx
    .delete(friendInvitations)
    .where(
      and(
        eq(friendInvitations.localUserId, userId),
        eq(friendInvitations.status, 'pending'),
        or(
          and(
            eq(friendInvitations.fromHandle, ownHandle),
            eq(friendInvitations.toHandle, otherHandle),
          ),
          and(
            eq(friendInvitations.fromHandle, otherHandle),
            eq(friendInvitations.toHandle, ownHandle),
          ),
        ),
      ),
    )
}
