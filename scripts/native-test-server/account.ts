import { permissions } from '../../server/src/constants/permissions'
import { roles } from '../../server/src/constants/roles'
import type { SessionSummary } from '../../server/src/types/auth.types'
import type { SessionUser } from '../../server/src/types/user.types'
import type { Serialized } from '../../server/src/types/wire.types'
import type { Tier } from '../../server/src/types/subscription.types'

/** Any bearer token signs in; this is the one the README and launch commands use. */
export const DEFAULT_TOKEN = 'native-test-session'
export const DOMAIN = 'parchment.test'

export const USER = {
  id: '6f1d3c2e-9a7b-4e15-8c3d-2b6a9e0f4d71',
  email: 'magellan@parchment.test',
  firstName: 'Ferdinand',
  lastName: 'Magellan',
  alias: 'magellan',
  picture: '/assets/avatar.jpg',
  onboardingCompletedAt: '2026-01-04T15:00:00.000Z',
} satisfies Serialized<SessionUser>

export const HANDLE = `${USER.alias}@${DOMAIN}`

/** The picture as an absolute URL on whichever host the app reached us on. */
export function sessionUser(origin: string): Serialized<SessionUser> {
  return { ...USER, picture: origin + USER.picture }
}

export const SUBSCRIPTION = {
  isPremium: true,
  isBasic: false,
  hasSubscription: true,
  tier: 'premium' as Tier,
}

export const ALL_PERMISSIONS = permissions.map((permission) => permission.id as string)
export const ROLE_IDS = roles.map((role) => role.id)

/** Permissions taken away at runtime, to check how the apps react to losing one. */
export const revokedPermissions = new Set<string>()

export function sessionAccess() {
  const held = ALL_PERMISSIONS.filter((id) => !revokedPermissions.has(id))
  return { permissions: held, subscription: SUBSCRIPTION, roles: ROLE_IDS }
}

const daysAgo = (days: number) => new Date(Date.now() - days * 86_400_000).toISOString()
const inDays = (days: number) => new Date(Date.now() + days * 86_400_000).toISOString()

export function sessions(): Serialized<SessionSummary>[] {
  return [
    { id: 'sess-iphone', current: true, createdAt: daysAgo(2), expiresAt: inDays(28), ipv4: '127.0.0.1', userAgent: 'Parchment/1.0 (iPhone; iOS 26.2)', platform: null, model: null, keyScope: null },
    { id: 'sess-watch', current: false, createdAt: daysAgo(2), expiresAt: inDays(28), ipv4: null, userAgent: 'ParchmentWatch/1.0 (Watch7,5; watchOS 26.2)', platform: 'watchos', model: 'Watch7,5', keyScope: 'watch-read' },
    { id: 'sess-mac', current: false, createdAt: daysAgo(9), expiresAt: inDays(21), ipv4: '127.0.0.1', userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 15_2) AppleWebKit/605.1.15 Safari/605.1.15', platform: null, model: null, keyScope: null },
    { id: 'sess-pixel', current: false, createdAt: daysAgo(15), expiresAt: inDays(15), ipv4: '127.0.0.1', userAgent: 'Parchment/1.0 (Android 16; Pixel 9 Pro)', platform: null, model: null, keyScope: null },
  ]
}
