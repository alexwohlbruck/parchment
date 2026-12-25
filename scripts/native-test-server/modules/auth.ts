import { createHash } from 'node:crypto'
import { permissions } from '../../../server/src/constants/permissions'
import { roles } from '../../../server/src/constants/roles'
import type { PasskeySummary } from '../../../server/src/types/passkey.types'
import type { Role } from '../../../server/src/types/user.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import { del, get, post, type Context, type Route } from '../router'
import { DEFAULT_TOKEN, DOMAIN, HANDLE, SUBSCRIPTION, sessionAccess, sessionUser, sessions } from '../account'
import { KM_VERSION, encryptionKey, signingKey } from '../identity'

function bearer(ctx: Context): string | null {
  const header = ctx.req.headers.get('authorization')
  return header?.startsWith('Bearer ') ? header.slice('Bearer '.length) : null
}

export const currentSession = (ctx: Context) => ({
  user: sessionUser(ctx.origin),
  token: bearer(ctx) ?? DEFAULT_TOKEN,
  subscription: SUBSCRIPTION,
})

export const identity = () => ({ handle: HANDLE, signingKey, encryptionKey, kmVersion: KM_VERSION, domain: DOMAIN })

export const passkeys = (): Serialized<PasskeySummary>[] => [
  { id: 'pk-1', name: 'iCloud Keychain', deviceType: 'multiDevice', backedUp: true, createdAt: '2026-01-04T15:00:00.000Z' },
]

export const roleList = (): Role[] => roles.map(({ id, name, description }) => ({ id, name, description, isDefault: true }))

export const routes: Route[] = [
  get('/', () => ({ status: 'ok', version: 'native-test-server' })),
  get('/health', () => ({ status: 'ok', version: 'native-test-server' })),
  get('/auth/sessions/current', currentSession),
  get('/auth/sessions/current/permissions', sessionAccess),
  get('/auth/sessions', sessions),
  del('/auth/sessions/:id', () => null),
  post('/auth/sessions/companion', () => ({
    token: `${DEFAULT_TOKEN}-watch`,
    expiresAt: new Date(Date.now() + 30 * 86_400_000).toISOString(),
    sessionId: 'sess-watch',
  })),
  post('/auth/verify', () => new Response(null, { status: 201 })),
  post('/auth/sessions', (ctx) => ({ token: DEFAULT_TOKEN, user: sessionUser(ctx.origin) })),
  post('/auth/device-codes', () => ({
    deviceCode: 'native-test-device-code',
    userCode: 'TST7PQ',
    verificationUri: 'https://map.parchment.app/link',
    interval: 5,
    expiresIn: 600,
  })),
  post('/auth/device-codes/token', () => ({
    token: DEFAULT_TOKEN,
    expiresAt: new Date(Date.now() + 30 * 86_400_000).toISOString(),
    sessionId: 'sess-wear',
  })),
  get('/auth/passkeys', passkeys),
  get('/auth/tokens', () => []),

  get('/users/me/identity', identity),
  get('/users/me/km-version', () => ({ kmVersion: KM_VERSION })),
  get('/users/me/wrapped-keys', () => ({ slots: [] })),
  get('/users/me/devices/:deviceId/wrap-secret', ({ params }) => ({
    secret: createHash('sha256').update(params.deviceId).digest('base64'),
  })),
  get('/users/me/revocations/pending', () => ({ revocations: [] })),
  get('/users/alias/check', () => ({ available: true })),
  get('/users/roles', roleList),
  get('/users/permissions', () => permissions.map(({ id, name }) => ({ id, name }))),
]
