import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { authMockModule, resetAuth, setAuthUser, TEST_USER } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'

let isAdmin = false
const createPersonalToken = mock(async (_user: string, name: string, scopes: string[], _days: unknown, unlimited = false) => ({
  id: 'tok-1',
  kind: 'personal',
  name,
  scopes,
  hint: 'pat_abc123',
  unlimited,
  createdAt: new Date(),
  lastUsedAt: null,
  expiresAt: null,
  secret: 'pat_secret',
}))

mock.module('../../middleware/auth.middleware', () => authMockModule())
mock.module('../../services/auth/access-token.service', () => ({
  createPersonalToken,
  listAccessTokens: async () => [],
  revokeAccessToken: async () => true,
  isScopedTokenSecret: () => false,
  tokenRateProfile: async () => null,
}))
mock.module('../../services/auth/auth.service', () => ({
  hasPermission: () => isAdmin,
}))
mock.module('../../services/auth/permissions.service', () => ({
  getPermissions: async () => (isAdmin ? ['*'] : []),
}))

const tokens = (await import('./access-token.controller')).default
const app = createTestApp(tokens)

const body = (unlimited?: boolean) => ({
  name: 'Script',
  scopes: ['places:read'],
  expiresInDays: null,
  ...(unlimited === undefined ? {} : { unlimited }),
})

beforeEach(() => {
  resetAuth()
  isAdmin = false
  createPersonalToken.mockClear()
})

describe('POST /auth/tokens', () => {
  test('creates an ordinary key for anyone', async () => {
    const res = await req(app).post('/auth/tokens', { body: body() })

    expect(res.status).toBe(201)
    expect(res.body.unlimited).toBe(false)
  })

  test('refuses an unlimited key without the permission', async () => {
    const res = await req(app).post('/auth/tokens', { body: body(true) })

    expect(res.status).toBe(403)
    expect(createPersonalToken).not.toHaveBeenCalled()
  })

  test('creates an unlimited key for an admin', async () => {
    isAdmin = true

    const res = await req(app).post('/auth/tokens', { body: body(true) })

    expect(res.status).toBe(201)
    expect(createPersonalToken).toHaveBeenCalledWith(TEST_USER.id, 'Script', ['places:read'], null, true)
    expect(res.body.unlimited).toBe(true)
  })
})

describe('access token rate limit', () => {
  test('revoking still works once the create limit is spent', async () => {
    setAuthUser({ ...TEST_USER, id: 'token-flood' })
    for (let i = 0; i < 20; i++) await req(app).post('/auth/tokens', { body: body() })

    expect((await req(app).post('/auth/tokens', { body: body() })).status).toBe(429)
    expect((await req(app).delete('/auth/tokens/tok-1')).status).toBe(204)
  })
})
