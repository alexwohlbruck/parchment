import { eq } from 'drizzle-orm'
import { db, type Tx } from '../../db'
import { users } from '../../schema/users.schema'
import { sessions } from '../../schema/sessions.schema'
import { integrations } from '../../schema/integrations.schema'
import { userFriendPins } from '../../schema/federation.schema'
import { plannedTrips } from '../../schema/planned-trips.schema'
import { billing } from '../../config'
import { logger } from '../../lib/logger'
import { purgeHandle } from '../identity/handle-references.service'
import { accountDeletionNoticeSweep, queueAccountDeletionNotices } from '../federation/account-deletion-notices.service'
import { closeUserConnections } from '../realtime/registry.service'
import { getPolar } from '../billing/polar.service'
import { osmAccountToken, revokeOsmToken } from '../osm/osm-account.service'
import { deleteStoredAvatar } from './avatar.service'
import { getUserHandle } from './user.service'
import { isOnlyAdmin } from './role.service'

export type AccountDeletionResult = 'deleted' | 'not-found' | 'last-admin'

/**
 * Rows with no cascading foreign key to `users`, or that point at the user by
 * handle. Everything else the user owns goes with the `users` row.
 */
async function deleteUnlinkedRows(tx: Tx, userId: string, handle: string | null) {
  await tx.delete(sessions).where(eq(sessions.userId, userId))
  await tx.delete(integrations).where(eq(integrations.userId, userId))
  await tx.delete(userFriendPins).where(eq(userFriendPins.userId, userId))
  await tx.delete(plannedTrips).where(eq(plannedTrips.userId, userId))
  if (handle) await purgeHandle(tx, handle)
}

/**
 * Deletes a user and everything they own in one transaction, then cleans up
 * what lives outside the database: their avatar file, their OpenStreetMap
 * token and their billing customer. Those steps are best-effort; a failure is
 * logged and doesn't bring the account back. Peer servers the user had any
 * relationship with are told through queued account deletion notices.
 */
export async function deleteAccount(userId: string): Promise<AccountDeletionResult> {
  const [user] = await db
    .select({ picture: users.picture, polarCustomerId: users.polarCustomerId })
    .from(users)
    .where(eq(users.id, userId))
    .limit(1)
  if (!user) return 'not-found'

  const handle = await getUserHandle(userId)
  const osmToken = await osmAccountToken(userId).catch(() => null)

  const deleted = await db.transaction(async (tx) => {
    if (await isOnlyAdmin(tx, userId)) return false
    if (handle) await queueAccountDeletionNotices(tx, userId, handle)
    await deleteUnlinkedRows(tx, userId, handle)
    await tx.delete(users).where(eq(users.id, userId))
    return true
  })
  if (!deleted) return 'last-admin'
  accountDeletionNoticeSweep.dueBy(Date.now())

  closeUserConnections(userId)
  await cleanUpExternal(userId, { ...user, osmToken })
  return 'deleted'
}

async function cleanUpExternal(
  userId: string,
  leftovers: { picture: string | null; polarCustomerId: string | null; osmToken: string | null },
) {
  const steps: [string, () => Promise<unknown>][] = [
    ['avatar', () => deleteStoredAvatar(userId, leftovers.picture)],
    ['osm-token', async () => leftovers.osmToken && revokeOsmToken(leftovers.osmToken)],
    [
      'polar-customer',
      async () =>
        billing.enabled &&
        leftovers.polarCustomerId &&
        getPolar().customers.delete({ id: leftovers.polarCustomerId }),
    ],
  ]
  for (const [step, run] of steps) {
    try {
      await run()
    } catch (err) {
      logger.warn({ err, userId, step }, 'Account deleted, but an external clean-up step failed')
    }
  }
}

