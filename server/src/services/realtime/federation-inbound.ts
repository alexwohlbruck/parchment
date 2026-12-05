/**
 * Inbound handler for the `REALTIME_EVENT` federation message.
 *
 * A peer server tells us: "event X, payload Y, should be delivered to
 * these local aliases." We resolve each alias to a userId on THIS server,
 * then re-publish through the event bus so the local-socket subscriber
 * fans it out to those users' connected tabs.
 *
 * Security:
 *   - The S2S auth layer (see federation-auth.service.ts) has already
 *     verified the calling server's signature + pin before dispatch
 *     reaches this handler — so we trust `senderHandle` to identify a
 *     real peer, just not a specific user.
 *   - Before dispatching, we check that each recipient alias actually
 *     has an accepted friendship row with the sender's handle. A peer
 *     can't spam our users with realtime events for people they're not
 *     friends with.
 *   - The payload must also name something the sender is party to: a
 *     resource the sender shared with that recipient, or a friendship
 *     between the two. Anything else is dropped for that recipient.
 *   - The `recipients.remoteHandles` on the re-published event is empty
 *     — we DO NOT forward further. Otherwise a two-peer cycle could
 *     amplify indefinitely.
 */

import type { FederationResult } from '../../types/federation.types'
import { and, eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { friendships } from '../../schema/friendships.schema'
import { incomingShares } from '../../schema/shares.schema'
import { buildHandle } from '../federation/federation.service'
import { parseHandle } from '../../lib/federation/handle'
import { publish } from './event-bus.service'
import { logger } from '../../lib/logger'

const PEER_EVENT_TYPES = new Set([
  'friendship:created',
  'friendship:removed',
  'friend-invitation:created',
  'friend-invitation:cancelled',
  'friend-invitation:rejected',
  'share:created',
  'share:revoked',
  'share:role-updated',
  'share:envelope-updated',
  'collection:updated',
  'collection:deleted',
  'collection:rotated',
  'collection:scheme-changed',
  'encrypted-point:created',
  'encrypted-point:updated',
  'encrypted-point:deleted',
  'user:profile-updated',
])

const MAX_RECIPIENTS = 200

/** What an event's payload claims to be about, checked per recipient. */
type EventSubject =
  | { kind: 'shared'; resourceId: string; resourceType?: string; recipientHandle?: string }
  | { kind: 'between'; handles: readonly string[] }
  | { kind: 'to'; handle: string }
  | { kind: 'profile'; alias?: string }

const field = (payload: Record<string, unknown>, key: string) =>
  typeof payload[key] === 'string' ? (payload[key] as string) : undefined

/** The subject an event names, or null when its payload lacks one. */
export function eventSubject(eventType: string, payload: unknown): EventSubject | null {
  if (!payload || typeof payload !== 'object') return null
  const p = payload as Record<string, unknown>

  const shared = (resourceId: string | undefined, resourceType?: string, recipientHandle?: string) =>
    resourceId ? ({ kind: 'shared', resourceId, resourceType, recipientHandle } as const) : null
  const between = (a: string | undefined, b: string | undefined) =>
    a && b ? ({ kind: 'between', handles: [a, b] } as const) : null

  switch (eventType) {
    case 'collection:updated':
    case 'collection:deleted':
    case 'collection:rotated':
    case 'collection:scheme-changed':
      return shared(field(p, 'id'), 'collection')
    case 'encrypted-point:created':
    case 'encrypted-point:updated':
    case 'encrypted-point:deleted':
      return shared(field(p, 'collectionId'), 'collection')
    case 'share:created':
    case 'share:role-updated':
    case 'share:envelope-updated':
      return shared(field(p, 'resourceId'), field(p, 'resourceType'), field(p, 'recipientHandle'))
    case 'share:revoked':
      return shared(field(p, 'resourceId'))
    case 'friendship:created':
    case 'friend-invitation:created':
    case 'friend-invitation:cancelled':
    case 'friend-invitation:rejected':
      return between(field(p, 'fromHandle'), field(p, 'toHandle'))
    case 'friendship:removed': {
      const handle = field(p, 'friendHandle')
      return handle ? { kind: 'to', handle } : null
    }
    case 'user:profile-updated':
      return { kind: 'profile', alias: field(p, 'alias') }
    default:
      return null
  }
}

async function senderSharedWith(
  userId: string,
  senderHandle: string,
  subject: Extract<EventSubject, { kind: 'shared' }>,
): Promise<boolean> {
  const [row] = await db
    .select({ id: incomingShares.id })
    .from(incomingShares)
    .where(
      and(
        eq(incomingShares.userId, userId),
        eq(incomingShares.senderHandle, senderHandle),
        eq(incomingShares.resourceId, subject.resourceId),
        subject.resourceType ? eq(incomingShares.resourceType, subject.resourceType) : undefined,
      ),
    )
    .limit(1)
  return !!row
}

async function subjectConcerns(
  subject: EventSubject,
  senderHandle: string,
  recipient: { id: string; alias: string | null },
): Promise<boolean> {
  if (!recipient.alias) return false
  const recipientHandle = buildHandle(recipient.alias)
  switch (subject.kind) {
    case 'shared':
      if (subject.recipientHandle && subject.recipientHandle !== recipientHandle) return false
      return senderSharedWith(recipient.id, senderHandle, subject)
    case 'between':
      return subject.handles.includes(senderHandle) && subject.handles.includes(recipientHandle)
    case 'to':
      return subject.handle === recipientHandle
    case 'profile':
      return !subject.alias || subject.alias === parseHandle(senderHandle)?.alias
  }
}

export async function handleIncomingRealtimeEvent(
  senderHandle: string,
  eventType: string,
  eventPayload: unknown,
  recipientAliases: string[],
): Promise<FederationResult> {
  if (!PEER_EVENT_TYPES.has(eventType)) {
    return { success: false, error: `Unsupported realtime event: ${eventType}` }
  }
  if (
    recipientAliases.length > MAX_RECIPIENTS ||
    !recipientAliases.every((alias) => typeof alias === 'string')
  ) {
    return { success: false, error: 'Invalid recipients' }
  }
  if (recipientAliases.length === 0) return { success: true }

  // Resolve aliases → userIds. Missing users (alias doesn't exist here)
  // are silently dropped.
  const localUsers = await db
    .select({ id: users.id, alias: users.alias })
    .from(users)
    .where(inArray(users.alias, recipientAliases))

  if (localUsers.length === 0) return { success: true }

  const subject = eventSubject(eventType, eventPayload)
  if (!subject) {
    logger.debug({ senderHandle, eventType }, 'Realtime event from peer names nothing')
    return { success: true }
  }

  // Friendship gate: only accept events for users who are currently
  // friends with the sender. Stops a peer from pushing updates to
  // arbitrary users they don't have a relationship with.
  const allowedUserIds: string[] = []
  for (const u of localUsers) {
    const [fs] = await db
      .select({ id: friendships.id })
      .from(friendships)
      .where(
        and(
          eq(friendships.userId, u.id),
          eq(friendships.friendHandle, senderHandle),
          eq(friendships.status, 'accepted'),
        ),
      )
      .limit(1)
    if (fs && (await subjectConcerns(subject, senderHandle, u))) allowedUserIds.push(u.id)
  }

  if (allowedUserIds.length === 0) {
    logger.debug(
      { senderHandle, eventType },
      'Realtime event from peer had no authorized local recipients',
    )
    return { success: true }
  }

  // Re-publish locally only — remoteHandles intentionally empty so we
  // don't forward back out.
  publish(eventType, eventPayload, {
    localUserIds: allowedUserIds,
    remoteHandles: [],
  })

  return { success: true }
}
