/**
 * Tells peer servers that one of our users deleted their account, and acts on
 * the same notice from peers.
 *
 * Sender: `queueAccountDeletionNotices` runs inside the deletion transaction
 * and records one notice per peer domain the user had any relationship with.
 * The sweep delivers them, server-signed, with exponential backoff.
 *
 * Receiver: `handleAccountDeletedNotice` purges every row that names the
 * handle, once the inbox has checked the sender hosts it.
 */

import { asc, eq, lte, min, or } from 'drizzle-orm'
import { db, type Tx } from '../../db'
import { accountDeletionNotices } from '../../schema/account-deletion-notices.schema'
import { friendships } from '../../schema/friendships.schema'
import { friendInvitations } from '../../schema/friend-invitations.schema'
import { incomingShares, shares } from '../../schema/shares.schema'
import { encryptedLocations, locationSharingConfig } from '../../schema/location.schema'
import { pendingRevocations } from '../../schema/pending-revocations.schema'
import {
  ACCOUNT_DELETED_PATH,
  isHostedBy,
  noticeRetryDelayMs,
  remotePeerDomains,
} from '../../lib/federation/account-deletion'
import { generateId } from '../../lib/id'
import { logger } from '../../lib/logger'
import { purgeHandle } from '../identity/handle-references.service'
import { publish } from '../realtime/event-bus.service'
import { dueSweep } from '../system/due-sweep.service'
import { getServerDomain, postSignedToPeer } from './federation.service'

const SWEEP_BATCH = 50

/** Every handle on the other side of one of the user's relationships. */
async function counterpartHandles(tx: Tx, userId: string): Promise<string[]> {
  const results = await Promise.all([
    tx.select({ h: friendships.friendHandle }).from(friendships).where(eq(friendships.userId, userId)),
    tx
      .select({ from: friendInvitations.fromHandle, to: friendInvitations.toHandle })
      .from(friendInvitations)
      .where(eq(friendInvitations.localUserId, userId)),
    tx.select({ h: shares.recipientHandle }).from(shares).where(eq(shares.userId, userId)),
    tx.select({ h: incomingShares.senderHandle }).from(incomingShares).where(eq(incomingShares.userId, userId)),
    tx
      .select({ h: locationSharingConfig.friendHandle })
      .from(locationSharingConfig)
      .where(eq(locationSharingConfig.userId, userId)),
    tx
      .select({ h: encryptedLocations.forFriendHandle })
      .from(encryptedLocations)
      .where(eq(encryptedLocations.userId, userId)),
    tx
      .select({ h: pendingRevocations.peerHandle })
      .from(pendingRevocations)
      .where(eq(pendingRevocations.userId, userId)),
  ])
  return results.flat().flatMap((row): string[] => Object.values(row))
}

/** Must run before the user's rows are deleted, in the same transaction. */
export async function queueAccountDeletionNotices(
  tx: Tx,
  userId: string,
  handle: string,
): Promise<string[]> {
  const domains = remotePeerDomains(await counterpartHandles(tx, userId), getServerDomain())
  if (domains.length === 0) return []
  await tx
    .insert(accountDeletionNotices)
    .values(domains.map((peerDomain) => ({ id: generateId(), handle, peerDomain })))
    .onConflictDoNothing()
  return domains
}

export async function sendAccountDeletedNotice(peerDomain: string, handle: string): Promise<void> {
  await postSignedToPeer(peerDomain, ACCOUNT_DELETED_PATH, { handle })
}

/** Attempts every due notice once. Delivered and exhausted notices are deleted. */
export async function deliverDueNotices(
  send: typeof sendAccountDeletedNotice = sendAccountDeletedNotice,
  now = new Date(),
): Promise<void> {
  const due = await db
    .select()
    .from(accountDeletionNotices)
    .where(lte(accountDeletionNotices.nextAttemptAt, now))
    .orderBy(asc(accountDeletionNotices.nextAttemptAt))
    .limit(SWEEP_BATCH)

  for (const notice of due) {
    try {
      await send(notice.peerDomain, notice.handle)
      await db.delete(accountDeletionNotices).where(eq(accountDeletionNotices.id, notice.id))
      continue
    } catch (err) {
      const attempts = notice.attempts + 1
      const delay = noticeRetryDelayMs(attempts)
      if (delay === null) {
        logger.warn(
          { peerDomain: notice.peerDomain, attempts, err: (err as Error).message },
          'Giving up on an account deletion notice',
        )
        await db.delete(accountDeletionNotices).where(eq(accountDeletionNotices.id, notice.id))
        continue
      }
      await db
        .update(accountDeletionNotices)
        .set({
          attempts,
          nextAttemptAt: new Date(now.getTime() + delay),
          lastError: (err as Error).message?.slice(0, 500) || 'Delivery failed',
        })
        .where(eq(accountDeletionNotices.id, notice.id))
    }
  }
}

async function nextNoticeAttempt(): Promise<Date | null> {
  const [row] = await db.select({ next: min(accountDeletionNotices.nextAttemptAt) }).from(accountDeletionNotices)
  return row?.next ?? null
}

export const accountDeletionNoticeSweep = dueSweep({
  name: 'Account deletion notice sweep',
  run: async (now) => {
    await deliverDueNotices(sendAccountDeletedNotice, now)
    return nextNoticeAttempt()
  },
})

export function startAccountDeletionNoticeSweep() {
  if (process.env.NODE_ENV === 'test') return
  accountDeletionNoticeSweep.start()
}

export type AccountDeletedResult = 'purged' | 'not-hosted-by-sender'

/** Local users holding a friendship, invitation or share with `handle`. */
async function affectedUserIds(tx: Tx, handle: string): Promise<string[]> {
  const rows = await Promise.all([
    tx.select({ id: friendships.userId }).from(friendships).where(eq(friendships.friendHandle, handle)),
    tx
      .select({ id: friendInvitations.localUserId })
      .from(friendInvitations)
      .where(or(eq(friendInvitations.fromHandle, handle), eq(friendInvitations.toHandle, handle))),
    tx.select({ id: shares.userId }).from(shares).where(eq(shares.recipientHandle, handle)),
    tx.select({ id: incomingShares.userId }).from(incomingShares).where(eq(incomingShares.senderHandle, handle)),
  ])
  return [...new Set(rows.flat().flatMap((r) => (r.id ? [r.id] : [])))]
}

/** Idempotent: a repeated notice finds nothing left to remove. */
export async function handleAccountDeletedNotice(
  handle: string,
  senderServerId: string,
): Promise<AccountDeletedResult> {
  if (!isHostedBy(handle, senderServerId)) return 'not-hosted-by-sender'

  const userIds = await db.transaction(async (tx) => {
    const ids = await affectedUserIds(tx, handle)
    await purgeHandle(tx, handle)
    return ids
  })

  if (userIds.length > 0) {
    publish('friendship:removed', { friendHandle: handle }, { localUserIds: userIds, remoteHandles: [] })
  }
  return 'purged'
}
