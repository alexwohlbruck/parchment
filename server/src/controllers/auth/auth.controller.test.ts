/**
 * Endpoint tests for the auth controller.
 *
 * The security-relevant behaviours pinned here:
 *   - `/verify` must not become an open-registration hole: in invite mode an
 *     unknown email 404s once any user exists, and only bootstraps a user on a
 *     genuinely empty instance;
 *   - the OTP exchange rejects a bad code with 401 and never mints a session;
 *   - session deletion is always scoped to the caller's own user id;
 *   - `/sessions/current` answers 204 (not 401) when signed out, because the
 *     client polls it to decide whether it *is* signed in.
 *
 * WebAuthn registration/authentication verification is mocked — the crypto is
 * @simplewebauthn's job and is covered by its own suite; what matters here is
 * the wiring and the guard placement.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { authMockModule, setAuthUser, resetAuth, TEST_USER } from '../../test/auth-mock'
import { createDbMock } from '../../test/db-mock'
import { createTestApp, req } from '../../test/app'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

let registrationMode = 'invite'
let billingEnabled = true

mock.module('../../config', () => ({
  get registrationMode() {
    return registrationMode
  },
  get billing() {
    return { enabled: billingEnabled }
  },
  appName: 'Parchment',
  origins: {
    clientOrigin: 'https://app.parchment.test',
    serverOrigin: 'https://api.parchment.test',
    clientHostname: 'app.parchment.test',
    passkeyOrigins: ['https://app.parchment.test'],
  },
  isSelfHosted: false,
}))

const createSession = mock(async (userId: string, _ctx: unknown, _watch?: unknown) => ({
  id: `session-for-${userId}`,
}))
const destroySession = mock(async (_sessionId: string | null, _cookie: unknown) => undefined)
const destroyAllSessions = mock(async (_userId: string) => undefined)
const destroyOtherSessions = mock(
  async (_userId: string, _sessionId: string, _deviceId: string) => undefined,
)
const sendEmailVerificationCode = mock(
  async (_email: string, _code: string) => true,
)
const getPermissions = mock(async (_userId: string) => ['library:read'])
const getRoles = mock(async (_userId: string) => [{ id: 'user' }])
const generatePrfAssertionOptions = mock(async (_userId: string) => ({
  challenge: 'chal',
}))
const generatePrfEnrollOptionsForCredential = mock(
  async (_userId: string, _credentialId: string) =>
    ({ challenge: 'chal' }) as unknown,
)

mock.module('../../services/auth/auth.service', () => ({
  sendEmailVerificationCode,
}))
mock.module('../../services/auth/session.service', () => ({
  createSession,
  destroySession,
  destroyAllSessions,
  destroyOtherSessions,
}))
let companionGrant: { token: string; expiresAt: Date; sessionId: string } | null = null
const createCompanionSession = mock(async (_userId: string, _parentId: string, _input: unknown) => companionGrant)
mock.module('../../services/auth/companion-session.service', () => ({ createCompanionSession }))
const forgetSessionDevices = mock(async (_sessionIds: string[]) => undefined)
mock.module('../../services/devices/devices.service', () => ({
  forgetSessionDevices,
  forgetUserDevices: mock(async () => undefined),
}))
mock.module('../../services/auth/webauthn-options.service', () => ({
  generateWebauthnOptions: mock(async () => ({ challenge: 'chal' })),
  generatePrfAssertionOptions,
  generatePrfEnrollOptionsForCredential,
  rpID: 'parchment.test',
}))
mock.module('../../services/auth/permissions.service', () => ({
  getPermissions,
  getRoles,
}))

let existingUser: any = { id: 'user-1', email: 'user@parchment.test' }
let anyUsersExist = true

const sessionUser = (id: string, email = 'user@parchment.test') => ({
  id,
  email,
  firstName: null,
  lastName: null,
  alias: null,
  picture: null,
  onboardingCompletedAt: null,
})

const fetchUserByEmail = mock(async (_email: string) => existingUser)
const fetchUser = mock(async (id: string) => ({ id, email: 'user@parchment.test' }))
const fetchSessionUser = mock(async (id: string): Promise<object> => sessionUser(id))
const fetchSessionUserByEmail = mock(
  async (_email: string) => existingUser && sessionUser(existingUser.id, existingUser.email),
)
const createOpenRegistrationUser = mock(async (email: string) => ({
  id: 'new-user',
  email,
}))
const hasUsers = mock(async () => anyUsersExist)

mock.module('../../services/user/user.service', () => ({
  fetchUser,
  fetchUserByEmail,
  fetchSessionUser,
  fetchSessionUserByEmail,
  createOpenRegistrationUser,
  hasUsers,
}))

const createServerToken = mock(
  async (_type: string, _userId: string, fixed?: string) => fixed ?? '12345678',
)
let tokenValidation: 'valid' | 'invalid' | 'expired' = 'valid'
const validateServerToken = mock(
  async (_token: string, _type: string, _userId: string) => tokenValidation,
)

mock.module('../../services/auth/token.service', () => ({
  createServerToken,
  validateServerToken,
}))

const getSubscriptionStatus = mock(async (_userId: string) => ({
  isPremium: false,
  isBasic: true,
  hasSubscription: true,
  tier: 'basic',
}))
mock.module('../../services/billing/subscription.service', () => ({ getSubscriptionStatus }))

const verifiedAssertion = { verified: true, authenticationInfo: { newCounter: 8 } }
const verifyAuthenticationResponse = mock(async (_opts: unknown) => verifiedAssertion)
const verifyRegistrationResponse = mock(
  async (_opts: unknown) => ({ verified: true }) as { verified: boolean; registrationInfo?: unknown },
)
mock.module('@simplewebauthn/server', () => ({
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
}))

mock.module('../../lib/id', () => ({ generateId: () => 'generated-id' }))
const { publicSessionId } = await import('../../lib/auth/public-session-id')
mock.module('../../lib/auth/passkey-aaguid', () => ({
  passkeyNameFromAAGUID: () => 'iCloud Keychain',
}))
mock.module('../../middleware/auth.middleware', () => ({
  ...authMockModule(),
  getSessionId: () => 'session-for-test-user-1',
}))

const auth = (await import('./auth.controller')).default
const app = createTestApp(auth)

beforeEach(() => {
  resetAuth()
  dbMock.reset()
  registrationMode = 'invite'
  billingEnabled = true
  existingUser = { id: 'user-1', email: 'user@parchment.test' }
  anyUsersExist = true
  tokenValidation = 'valid'
  createSession.mockClear()
  createCompanionSession.mockClear()
  companionGrant = { token: 'watch-token', expiresAt: new Date('2027-01-10T00:00:00Z'), sessionId: 'watch-public-id' }
  destroySession.mockClear()
  destroyAllSessions.mockClear()
  destroyOtherSessions.mockClear()
  sendEmailVerificationCode.mockClear()
  sendEmailVerificationCode.mockImplementation(async () => true)
  createServerToken.mockClear()
  validateServerToken.mockClear()
  fetchUserByEmail.mockClear()
  createOpenRegistrationUser.mockClear()
  hasUsers.mockClear()
  getPermissions.mockClear()
  getRoles.mockClear()
  getSubscriptionStatus.mockClear()
  generatePrfAssertionOptions.mockClear()
  verifyAuthenticationResponse.mockClear()
  verifyAuthenticationResponse.mockImplementation(async () => verifiedAssertion)
  verifyRegistrationResponse.mockClear()
  verifyRegistrationResponse.mockImplementation(async () => ({ verified: true }))
  generatePrfEnrollOptionsForCredential.mockClear()
  generatePrfEnrollOptionsForCredential.mockImplementation(async () => ({
    challenge: 'chal',
  }))
})

describe('POST /auth/verify', () => {
  test('issues an OTP for a known user', async () => {
    const res = await req(app).post('/auth/verify', {
      body: { email: 'user@parchment.test' },
    })

    expect(res.status).toBe(201)
    expect(createServerToken).toHaveBeenCalled()
    expect(sendEmailVerificationCode).toHaveBeenCalled()
  })

  test('404s for an unknown email in invite mode once users exist', async () => {
    existingUser = null
    anyUsersExist = true

    const res = await req(app).post('/auth/verify', {
      body: { email: 'stranger@parchment.test' },
    })

    // Invite-only: this endpoint must not double as open registration.
    expect(res.status).toBe(404)
    expect(createOpenRegistrationUser).not.toHaveBeenCalled()
  })

  test('bootstraps the first user on an empty invite-mode instance', async () => {
    existingUser = null
    anyUsersExist = false

    const res = await req(app).post('/auth/verify', {
      body: { email: 'founder@parchment.test' },
    })

    expect(res.status).toBe(201)
    expect(createOpenRegistrationUser).toHaveBeenCalledWith('founder@parchment.test')
  })

  // Open-registration mode is covered in auth.controller.open-mode.test.ts —
  // `registrationMode` is read from the config module namespace at import, so
  // a second value needs its own module registry.

  test('uses the configured code and skips email for the app tester account', async () => {
    process.env.APP_TESTER_EMAIL = 'tester@parchment.test'
    process.env.APP_TESTER_CODE = '13572468'
    existingUser = { id: 'tester', email: 'tester@parchment.test' }

    const res = await req(app).post('/auth/verify', {
      body: { email: 'tester@parchment.test' },
    })

    expect(res.status).toBe(201)
    expect(createServerToken.mock.calls[0][2]).toBe('13572468')
    expect(sendEmailVerificationCode).not.toHaveBeenCalled()
  })

  test('emails a random code to the tester when no tester code is set', async () => {
    process.env.APP_TESTER_EMAIL = 'tester@parchment.test'
    delete process.env.APP_TESTER_CODE
    existingUser = { id: 'tester', email: 'tester@parchment.test' }

    const res = await req(app).post('/auth/verify', {
      body: { email: 'tester@parchment.test' },
    })

    expect(res.status).toBe(201)
    expect(createServerToken.mock.calls[0][2]).toBeUndefined()
    expect(sendEmailVerificationCode).toHaveBeenCalled()
  })

  test('500s when the verification email fails to send', async () => {
    sendEmailVerificationCode.mockResolvedValueOnce(false)

    const res = await req(app).post('/auth/verify', {
      body: { email: 'user@parchment.test' },
    })

    expect(res.status).toBe(500)
  })

  test('422s on a malformed email', async () => {
    const res = await req(app).post('/auth/verify', { body: { email: 'not-an-email' } })

    expect(res.status).toBe(422)
    expect(createServerToken).not.toHaveBeenCalled()
  })

  test('is unauthenticated — sign-in starts here', async () => {
    setAuthUser(null)

    const res = await req(app).post('/auth/verify', {
      body: { email: 'user@parchment.test' },
    })

    expect(res.status).toBe(201)
  })
})

describe('POST /auth/sessions — OTP exchange', () => {
  const body = {
    method: 'otp',
    email: 'user@parchment.test',
    token: '12345678',
  }

  test('exchanges a valid OTP for a session token', async () => {
    const res = await req(app).post('/auth/sessions', { body })

    expect(res.status).toBe(200)
    expect(res.body.token).toBe('session-for-user-1')
    expect(res.body.user.id).toBe('user-1')
  })

  test('marks a watch signing in on its own as that watch', async () => {
    const watch = { platform: 'wearos', model: 'Pixel Watch 3', deviceId: '0b6f8f3e-2c1d-4f6a-9a1e-6d2f3c4b5a69' }
    const res = await req(app).post('/auth/sessions', { body: { ...body, ...watch } })

    expect(res.status).toBe(200)
    expect(createSession.mock.calls[0][2]).toEqual(watch)
  })

  test('a plain sign-in is not a watch', async () => {
    await req(app).post('/auth/sessions', { body })

    expect(createSession.mock.calls[0][2]).toBeNull()
  })

  test('validates the OTP against that user before minting anything', async () => {
    await req(app).post('/auth/sessions', { body })

    expect(validateServerToken).toHaveBeenCalledWith('12345678', 'otp', 'user-1')
  })

  test('401s on an invalid OTP and mints no session', async () => {
    tokenValidation = 'invalid'

    const res = await req(app).post('/auth/sessions', { body })

    expect(res.status).toBe(401)
    expect(createSession).not.toHaveBeenCalled()
  })

  test('401s on an expired OTP and says so', async () => {
    // A stale code and a wrong code are different problems for the user: one
    // means request a new one, the other means check what you typed.
    tokenValidation = 'expired'

    const res = await req(app).post('/auth/sessions', { body })

    expect(res.status).toBe(401)
    expect(res.body.message).toMatch(/expired/i)
    expect(createSession).not.toHaveBeenCalled()
  })

  test('404s for an unknown email', async () => {
    existingUser = null

    const res = await req(app).post('/auth/sessions', { body })

    expect(res.status).toBe(404)
    expect(validateServerToken).not.toHaveBeenCalled()
  })

  test('422s without a token', async () => {
    const res = await req(app).post('/auth/sessions', {
      body: { method: 'otp', email: 'user@parchment.test' },
    })

    expect(res.status).toBe(422)
  })

  test('422s on an unknown sign-in method', async () => {
    const res = await req(app).post('/auth/sessions', {
      body: { ...body, method: 'password' },
    })

    expect(res.status).toBe(422)
  })

  test('is reachable without an existing session', async () => {
    setAuthUser(null)

    const res = await req(app).post('/auth/sessions', { body })

    expect(res.status).toBe(200)
  })
})

describe('session teardown', () => {
  test('DELETE /auth/sessions signs the caller out', async () => {
    const res = await req(app).delete('/auth/sessions')

    expect(res.status).toBe(204)
    expect(destroySession).toHaveBeenCalled()
  })

  test('DELETE /auth/sessions ends the session the request carries, cookie or bearer', async () => {
    const res = await req(app).delete('/auth/sessions', {
      headers: { Authorization: 'Bearer session-for-test-user-1' },
    })

    expect(res.status).toBe(204)
    expect(destroySession.mock.calls.at(-1)?.[0]).toBe('session-for-test-user-1')
  })

  test('DELETE /auth/sessions waits for the session to be destroyed', async () => {
    destroySession.mockImplementationOnce(async () => {
      throw new Error('db down')
    })

    const res = await req(app).delete('/auth/sessions')

    expect(res.status).not.toBe(204)
  })

  test('DELETE /auth/sessions/all destroys every session for the caller', async () => {
    const res = await req(app).delete('/auth/sessions/all')

    expect(res.status).toBe(204)
    expect(destroyAllSessions).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('DELETE /auth/sessions/all rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).delete('/auth/sessions/all')

    expect(res.status).toBe(401)
    expect(destroyAllSessions).not.toHaveBeenCalled()
  })

  test('DELETE /auth/sessions/others keeps the current session', async () => {
    const res = await req(app).delete('/auth/sessions/others', {
      body: { deviceId: 'device-abc123' },
    })

    expect(res.status).toBe(204)
    expect(destroyOtherSessions).toHaveBeenCalledWith(
      TEST_USER.id,
      'test-session-1',
      'device-abc123',
    )
  })

  test('DELETE /auth/sessions/others 422s on a malformed device id', async () => {
    const res = await req(app).delete('/auth/sessions/others', {
      body: { deviceId: 'bad id!' },
    })

    expect(res.status).toBe(422)
    expect(destroyOtherSessions).not.toHaveBeenCalled()
  })

  test('DELETE /auth/sessions/:id deletes the caller’s session it names', async () => {
    dbMock.queueSelect([{ id: 'session-1' }, { id: 'session-2' }])

    const res = await req(app).delete(`/auth/sessions/${publicSessionId('session-2')}`)

    expect(res.status).toBe(204)
    expect(dbMock.deleteCount).toBe(1)
    expect(forgetSessionDevices).toHaveBeenCalledWith(['session-2'])
  })

  test('DELETE /auth/sessions/:id ignores an id outside the caller’s sessions', async () => {
    dbMock.queueSelect([{ id: 'session-1' }])

    const res = await req(app).delete('/auth/sessions/session-1')

    expect(res.status).toBe(204)
    expect(dbMock.deleteCount).toBe(0)
  })

  test('DELETE /auth/sessions/:id rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).delete('/auth/sessions/some-session')

    expect(res.status).toBe(401)
    expect(dbMock.deleteCount).toBe(0)
  })
})

describe('POST /auth/sessions/companion', () => {
  const watch = {
    platform: 'watchos',
    model: 'Watch7,5',
    appVersion: '1.4.0',
    deviceId: '9b2c1e7a-4f3d-4a8b-b5e6-0c1d2e3f4a5b',
  }

  test("mints the watch's session as a child of the caller's", async () => {
    const res = await req(app).post('/auth/sessions/companion', { body: watch })

    expect(res.status).toBe(201)
    expect(res.body).toEqual({
      token: 'watch-token',
      expiresAt: '2027-01-10T00:00:00.000Z',
      sessionId: 'watch-public-id',
    })
    expect(createCompanionSession).toHaveBeenCalledWith(TEST_USER.id, 'test-session-1', watch)
  })

  test('403s when the caller may not sign a watch in', async () => {
    companionGrant = null

    const res = await req(app).post('/auth/sessions/companion', { body: watch })

    expect(res.status).toBe(403)
  })

  test('needs a session and a well-formed watch', async () => {
    expect((await req(app).post('/auth/sessions/companion', { body: { ...watch, platform: 'ios' } })).status).toBe(422)
    setAuthUser(null)
    expect((await req(app).post('/auth/sessions/companion', { body: watch })).status).toBe(401)
    expect(createCompanionSession).not.toHaveBeenCalled()
  })

  test('allows 10 an hour per user', async () => {
    setAuthUser({ ...TEST_USER, id: 'watch-collector' })
    for (let i = 0; i < 10; i++) {
      expect((await req(app).post('/auth/sessions/companion', { body: watch })).status).toBe(201)
    }

    expect((await req(app).post('/auth/sessions/companion', { body: watch })).status).toBe(429)
  })
})

describe('GET /auth/sessions/current', () => {
  test('returns the user, token and subscription when signed in', async () => {
    const res = await req(app).get('/auth/sessions/current')

    expect(res.status).toBe(200)
    expect(res.body.user.id).toBe(TEST_USER.id)
    expect(res.body.subscription.tier).toBe('basic')
  })

  test('sends only the session fields, whatever the lookup returns', async () => {
    fetchSessionUser.mockResolvedValueOnce({
      ...sessionUser(TEST_USER.id),
      polarCustomerId: 'cus_1',
      kmVersion: 1,
    })

    const res = await req(app).get('/auth/sessions/current')

    expect(Object.keys(res.body.user).sort()).toEqual(
      Object.keys(sessionUser(TEST_USER.id)).sort(),
    )
  })

  test('echoes the token only to a bearer-authenticated caller', async () => {
    const cookie = await req(app).get('/auth/sessions/current')
    expect(cookie.body.token).toBeUndefined()

    const bearer = await req(app).get('/auth/sessions/current', {
      headers: { Authorization: 'Bearer session-for-test-user-1' },
    })
    expect(bearer.body.token).toBe('session-for-test-user-1')
  })

  test('answers 204 when signed out, not 401', async () => {
    // The client polls this to decide whether it *is* signed in, so a signed
    // out caller must get the handler's `if (!user)` branch rather than a
    // guard rejection. That branch was unreachable until the `/all` and
    // `/others` routes were moved into their own `.group('')` scope: Elysia's
    // `.use()` leaks forward, so their requireAuth was inherited here.
    setAuthUser(null)

    const res = await req(app).get('/auth/sessions/current')

    expect(res.status).toBe(204)
  })

  test('sign-in and sign-out stay reachable without a session', async () => {
    // Same guard-leak class as above: these sit on the /sessions instance
    // alongside requireAuth'd routes. Pinned so a future route added in the
    // wrong place can't quietly lock anonymous callers out of signing in.
    setAuthUser(null)

    const signIn = await req(app).post('/auth/sessions', {
      body: { method: 'otp', email: TEST_USER.email, token: '12345678' },
    })
    expect(signIn.status).toBe(200)

    const signOut = await req(app).delete('/auth/sessions')
    expect(signOut.status).toBe(204)
  })
})

describe('GET /auth/sessions/current/permissions', () => {
  test('returns permissions, roles and subscription together', async () => {
    const res = await req(app).get('/auth/sessions/current/permissions')

    expect(res.status).toBe(200)
    expect(res.body.permissions).toEqual(['library:read'])
    expect(res.body.roles).toEqual(['user'])
    expect(res.body.subscription.tier).toBe('basic')
  })

  // The billing-disabled shape is covered in auth.controller.open-mode.test.ts.

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).get('/auth/sessions/current/permissions')

    expect(res.status).toBe(401)
    expect(getPermissions).not.toHaveBeenCalled()
  })
})

describe('GET /auth/sessions', () => {
  test('lists the caller’s sessions without their tokens', async () => {
    const row = { createdAt: new Date(), expiresAt: new Date(), ipv4: null, userAgent: null }
    dbMock.queueSelect([
      { id: 'session-for-test-user-1', ...row },
      { id: 'session-2', ...row },
    ])

    const res = await req(app).get('/auth/sessions')

    expect(res.status).toBe(200)
    expect(res.body.map((s: any) => s.id)).toEqual([
      publicSessionId('session-for-test-user-1'),
      publicSessionId('session-2'),
    ])
    expect(res.body.map((s: any) => s.current)).toEqual([true, false])
    expect(JSON.stringify(res.body)).not.toContain('session-2"')
  })

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).get('/auth/sessions')

    expect(res.status).toBe(401)
  })
})

describe('PUT /auth/sessions/current/key-scope', () => {
  const watchAgent = 'Parchment/1.4.0 (watchOS; Watch7,5)'

  test("records a watch's read keys, shown on its Sessions row", async () => {
    dbMock.queueSelect([{ userAgent: watchAgent }])
    const res = await req(app).put('/auth/sessions/current/key-scope', { body: { scope: 'watch-read' } })
    expect(res.status).toBe(204)

    const row = { createdAt: new Date(), expiresAt: new Date(), ipv4: null }
    dbMock.queueSelect([{ id: 'session-for-test-user-1', ...row, userAgent: watchAgent, keyScope: 'watch-read' }])
    const listed = await req(app).get('/auth/sessions')
    expect(listed.body[0]).toMatchObject({ platform: 'watchos', keyScope: 'watch-read' })
  })

  test("refuses a session that isn't a watch's", async () => {
    dbMock.queueSelect([{ userAgent: 'Mozilla/5.0' }])
    const res = await req(app).put('/auth/sessions/current/key-scope', { body: { scope: 'watch-read' } })
    expect(res.status).toBe(403)
  })

  test('accepts only a known scope', async () => {
    const res = await req(app).put('/auth/sessions/current/key-scope', { body: { scope: 'seed' } })
    expect(res.status).toBe(422)
  })
})

describe('passkey management', () => {
  test('lists the caller’s passkeys without their key material', async () => {
    dbMock.queueSelect([
      {
        id: 'pk-1',
        name: 'iCloud Keychain',
        publicKey: 'pQECAyYgASFYIA',
        userId: 'user-1',
        counter: 7,
        deviceType: 'multiDevice',
        backedUp: true,
        transports: 'internal',
        createdAt: new Date('2026-01-01'),
      },
    ])

    const res = await req(app).get('/auth/passkeys')

    expect(res.status).toBe(200)
    expect(res.body).toEqual([
      {
        id: 'pk-1',
        name: 'iCloud Keychain',
        deviceType: 'multiDevice',
        backedUp: true,
        createdAt: '2026-01-01T00:00:00.000Z',
      },
    ])
  })

  test('deleting a passkey is scoped to the caller', async () => {
    const res = await req(app).delete('/auth/passkeys/pk-1')

    expect(res.status).toBe(204)
    expect(dbMock.deleteCount).toBe(1)
  })

  test('passkey routes reject an unauthenticated caller', async () => {
    setAuthUser(null)

    expect((await req(app).get('/auth/passkeys')).status).toBe(401)
    expect((await req(app).delete('/auth/passkeys/pk-1')).status).toBe(401)
  })
})

describe('passkey sign-in', () => {
  const assertion = {
    id: 'cred-1',
    rawId: 'cred-1',
    response: {
      authenticatorData: 'a',
      clientDataJSON: 'c',
      signature: 's',
      userHandle: 'u',
    },
    type: 'public-key',
    clientExtensionResults: {},
    authenticatorAttachment: 'platform',
  }

  test('issues the challenge as an httpOnly cookie', async () => {
    const res = await req(app).post('/auth/passkeys/authenticate/options')

    const cookie = res.headers.get('set-cookie') ?? ''
    expect(cookie).toContain('challenge=chal')
    expect(cookie).toContain('HttpOnly')
    expect(cookie).toContain('SameSite=Lax')
  })

  test('stores the new signature counter and clears the challenge', async () => {
    dbMock.queueSelect([
      { id: 'cred-1', publicKey: '', counter: 7, transports: 'internal', userId: 'user-1' },
    ])

    const res = await req(app).post('/auth/passkeys/authenticate/verify', {
      body: assertion,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(201)
    expect(dbMock.updated).toContainEqual({ counter: 8 })
    expect(res.headers.get('set-cookie') ?? '').toMatch(/challenge=;|Max-Age=0|Expires=Thu, 01 Jan 1970/)
  })

  test('401s without a challenge cookie, before looking the passkey up', async () => {
    const res = await req(app).post('/auth/passkeys/authenticate/verify', { body: assertion })

    expect(res.status).toBe(401)
    expect(dbMock.selectCount).toBe(0)
  })

  test('401s for a passkey the server does not know and keeps the challenge', async () => {
    dbMock.queueSelect([])

    const res = await req(app).post('/auth/passkeys/authenticate/verify', {
      body: assertion,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(401)
    expect(verifyAuthenticationResponse).not.toHaveBeenCalled()
    expect(res.headers.get('set-cookie')).toBeNull()
  })

  test('checks the assertion against the stored credential and the cookie challenge', async () => {
    dbMock.queueSelect([
      { id: 'cred-1', publicKey: 'cHVi', counter: 7, transports: 'internal,hybrid', userId: 'user-1' },
    ])

    const res = await req(app).post('/auth/passkeys/authenticate/verify', {
      body: assertion,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.body).toEqual({
      token: 'session-for-user-1',
      user: sessionUser('user-1'),
    })
    expect(verifyAuthenticationResponse.mock.calls[0][0]).toMatchObject({
      expectedChallenge: 'chal',
      expectedOrigin: ['https://app.parchment.test'],
      expectedRPID: 'parchment.test',
      authenticator: {
        credentialID: 'cred-1',
        counter: 7,
        transports: ['internal', 'hybrid'],
      },
    })
  })

  test('a failed assertion clears the challenge, mints no session and leaves the counter', async () => {
    dbMock.queueSelect([
      { id: 'cred-1', publicKey: '', counter: 7, transports: 'internal', userId: 'user-1' },
    ])
    verifyAuthenticationResponse.mockImplementation(
      async () => ({ verified: false }) as unknown as typeof verifiedAssertion,
    )

    const res = await req(app).post('/auth/passkeys/authenticate/verify', {
      body: assertion,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(401)
    expect(dbMock.updateCount).toBe(0)
    expect(createSession).not.toHaveBeenCalled()
    expect(res.headers.get('set-cookie') ?? '').toMatch(/challenge=;|Max-Age=0|Expires=Thu, 01 Jan 1970/)
  })
})

describe('passkey registration', () => {
  const attestation = {
    id: 'cred-9',
    rawId: 'cred-9',
    response: {
      clientDataJSON: 'c',
      attestationObject: 'a',
      transports: ['internal'],
    },
    authenticatorAttachment: 'platform',
    type: 'public-key',
  }
  const registrationInfo = {
    credentialID: 'cred-9',
    credentialPublicKey: new Uint8Array([1, 2, 3]),
    counter: 0,
    credentialDeviceType: 'multiDevice',
    credentialBackedUp: true,
    aaguid: 'aaguid',
  }

  test('issues the challenge as a cookie', async () => {
    const res = await req(app).post('/auth/passkeys/register/options')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ challenge: 'chal' })
    expect(res.headers.get('set-cookie') ?? '').toContain('challenge=chal')
  })

  test('400s without a challenge cookie', async () => {
    const res = await req(app).post('/auth/passkeys/register/verify', { body: attestation })

    expect(res.status).toBe(400)
    expect(verifyRegistrationResponse).not.toHaveBeenCalled()
  })

  test('401s when the attestation does not verify', async () => {
    verifyRegistrationResponse.mockImplementation(async () => ({ verified: false }))

    const res = await req(app).post('/auth/passkeys/register/verify', {
      body: attestation,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(401)
    expect(dbMock.insertCount).toBe(0)
  })

  test('401s when verification carries no registration info', async () => {
    const res = await req(app).post('/auth/passkeys/register/verify', {
      body: attestation,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(401)
    expect(dbMock.insertCount).toBe(0)
  })

  test('stores the credential under the caller, named after its authenticator', async () => {
    verifyRegistrationResponse.mockImplementation(async () => ({ verified: true, registrationInfo }))
    dbMock.queueReturning([{ id: 'cred-9', name: 'iCloud Keychain', publicKey: 'AQID' }])

    const res = await req(app).post('/auth/passkeys/register/verify', {
      body: attestation,
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ id: 'cred-9', name: 'iCloud Keychain' })
    expect(dbMock.inserted).toEqual([
      {
        id: 'cred-9',
        name: 'iCloud Keychain',
        publicKey: 'AQID',
        userId: TEST_USER.id,
        counter: 0,
        deviceType: 'multiDevice',
        backedUp: true,
        transports: 'internal',
      },
    ])
    expect(verifyRegistrationResponse.mock.calls[0][0]).toMatchObject({
      expectedChallenge: 'chal',
      expectedOrigin: ['https://app.parchment.test'],
      expectedRPID: 'parchment.test',
      requireUserVerification: true,
    })
    expect(res.headers.get('set-cookie') ?? '').toMatch(/challenge=;|Max-Age=0|Expires=Thu, 01 Jan 1970/)
  })

  test('stores a passkey whose client sent no transports', async () => {
    verifyRegistrationResponse.mockImplementation(async () => ({ verified: true, registrationInfo }))
    dbMock.queueReturning([{ id: 'cred-9' }])
    const { transports: _, ...response } = attestation.response

    const res = await req(app).post('/auth/passkeys/register/verify', {
      body: { ...attestation, response },
      headers: { cookie: 'challenge=chal' },
    })

    expect(res.status).toBe(200)
    expect((dbMock.inserted[0] as { transports: string }).transports).toBe('')
  })

  test('a name sent by the client wins', async () => {
    verifyRegistrationResponse.mockImplementation(async () => ({ verified: true, registrationInfo }))
    dbMock.queueReturning([{ id: 'cred-9' }])

    await req(app).post('/auth/passkeys/register/verify', {
      body: { ...attestation, name: '  Work laptop  ' },
      headers: { cookie: 'challenge=chal' },
    })

    expect((dbMock.inserted[0] as { name: string }).name).toBe('Work laptop')
  })

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).post('/auth/passkeys/register/verify', { body: attestation })

    expect(res.status).toBe(401)
  })
})

describe('PRF option endpoints', () => {
  test('assertion options are minted for the caller', async () => {
    const res = await req(app).post('/auth/passkeys/prf-assert/options')

    expect(res.status).toBe(200)
    expect(generatePrfAssertionOptions).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('enroll options are scoped to one credential', async () => {
    const res = await req(app).post('/auth/passkeys/cred-1/prf-enroll/options')

    expect(res.status).toBe(200)
    expect(generatePrfEnrollOptionsForCredential).toHaveBeenCalledWith(
      TEST_USER.id,
      'cred-1',
    )
  })

  test('enroll options 404 for a credential the caller does not own', async () => {
    generatePrfEnrollOptionsForCredential.mockResolvedValueOnce(null)

    const res = await req(app).post('/auth/passkeys/someone-elses/prf-enroll/options')

    expect(res.status).toBe(404)
  })

  test('both reject an unauthenticated caller', async () => {
    setAuthUser(null)

    expect((await req(app).post('/auth/passkeys/prf-assert/options')).status).toBe(401)
    expect(
      (await req(app).post('/auth/passkeys/cred-1/prf-enroll/options')).status,
    ).toBe(401)
  })

  test('429s past 30 assertion-option requests a minute', async () => {
    // These hand out WebAuthn challenges; a session holder could otherwise
    // burn them in a loop.
    setAuthUser({ ...TEST_USER, id: 'prf-flood' })

    let last = { status: 200 } as { status: number }
    for (let i = 0; i < 31; i++) {
      last = await req(app).post('/auth/passkeys/prf-assert/options')
    }

    expect(last.status).toBe(429)
  })

  test('the assertion limit leaves the other passkey routes alone', async () => {
    setAuthUser({ ...TEST_USER, id: 'prf-flood-neighbours' })
    for (let i = 0; i < 31; i++) await req(app).post('/auth/passkeys/prf-assert/options')

    expect((await req(app).post('/auth/passkeys/cred-1/prf-enroll/options')).status).toBe(200)
    expect((await req(app).delete('/auth/passkeys/pk-1')).status).toBe(204)
  })
})

describe('sign-in rate limits', () => {
  const fromIp = (ip: string) => ({ 'x-forwarded-for': ip })

  test('stops guessing a code after 10 attempts for one address', async () => {
    tokenValidation = 'invalid'
    const attempt = (i: number) =>
      req(app).post('/auth/sessions', {
        body: { method: 'otp', email: 'guess@parchment.test', token: '00000000' },
        headers: fromIp(`10.1.0.${i}`),
      })

    for (let i = 0; i < 10; i++) expect((await attempt(i)).status).toBe(401)
    const blocked = await attempt(10)

    expect(blocked.status).toBe(429)
    expect(Number(blocked.headers.get('retry-after'))).toBeGreaterThan(0)
    expect(validateServerToken).toHaveBeenCalledTimes(10)
  })

  test('the attempt budget is per address, case-insensitive', async () => {
    tokenValidation = 'invalid'
    const attempt = (email: string, i: number) =>
      req(app).post('/auth/sessions', {
        body: { method: 'otp', email, token: '00000000' },
        headers: fromIp(`10.2.0.${i}`),
      })

    for (let i = 0; i < 10; i++) await attempt('Case@parchment.test', i)

    expect((await attempt('case@parchment.test', 10)).status).toBe(429)
    expect((await attempt('other@parchment.test', 11)).status).toBe(401)
  })

  test('sends at most 5 codes to one address', async () => {
    const request = (i: number) =>
      req(app).post('/auth/verify', {
        body: { email: 'inbox@parchment.test' },
        headers: fromIp(`10.3.0.${i}`),
      })

    for (let i = 0; i < 5; i++) expect((await request(i)).status).toBe(201)

    expect((await request(5)).status).toBe(429)
    expect(sendEmailVerificationCode).toHaveBeenCalledTimes(5)
  })

  test('one IP is cut off after 30 sign-in requests a minute', async () => {
    const request = (i: number) =>
      req(app).post('/auth/verify', {
        body: { email: `spray-${i}@parchment.test` },
        headers: fromIp('10.4.0.1'),
      })

    for (let i = 0; i < 30; i++) await request(i)

    expect((await request(30)).status).toBe(429)
  })
})
