import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { billing } from '../../config'
import { users } from '../../schema/users.schema'
import { getSubscriptionStatus } from '../billing/subscription.service'
import { getPermissions, getRoles } from './permissions.service'

/** With billing off, every account has everything. */
const UNBILLED_SUBSCRIPTION = {
  isPremium: true,
  isBasic: false,
  hasSubscription: false,
  tier: 'premium' as const,
}

function subscriptionFor(userId: string) {
  return billing.enabled ? getSubscriptionStatus(userId) : UNBILLED_SUBSCRIPTION
}

export async function getCurrentAccount(userId: string) {
  const user = (await db.select().from(users).where(eq(users.id, userId)))[0]
  const subscription = await subscriptionFor(userId)
  return { user, subscription }
}

export async function getSessionAccess(userId: string) {
  const [permissions, subscription, userRoles] = await Promise.all([
    getPermissions(userId),
    subscriptionFor(userId),
    getRoles(userId),
  ])
  return { permissions, subscription, roles: userRoles.map((r) => r.id) }
}
