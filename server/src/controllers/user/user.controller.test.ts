/**
 * Endpoint tests for the user controller.
 *
 * The privilege-escalation guard on invite is the headline: a caller without
 * USERS_UPDATE may only grant the default 'user' role plus roles they already
 * hold, so an alpha tester can invite other alpha testers but nobody can mint
 * an account above their own level.
 *
 * Also pinned: duplicate emails surface as 409 rather than a 500 from the
 * Postgres unique violation, impersonation is refused outside development,
 * key rotation reports a lost CAS race as 409 (nothing written), and the
 * identity reset needs its literal confirmation string.
 */

import { DEFAULT_ASK_PREFERENCES } from '../../types/ask-preferences.types'
import { describe, test, expect, mock, beforeEach } from 'bun:test'
import {
  authMockModule,
  setAuthUser,
  setHasPermission,
  resetAuth,
  TEST_USER,
} from '../../test/auth-mock'
import { createDbMock } from '../../test/db-mock'
import { createTestApp, req } from '../../test/app'
import { PermissionId } from '../../types/auth.types'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

let permissions: string[] = []
let callerRoles: { id: string }[] = [{ id: 'user' }]

const userRow = (over: Record<string, unknown>) => ({
  firstName: null,
  lastName: null,
  alias: null,
  picture: null,
  signingKey: 'signing-public-key',
  polarCustomerId: 'polar-customer',
  createdAt: null,
  onboardingCompletedAt: null,
  ...over,
})

const getPermissions = mock(async (_userId: string) => permissions)
const getRoles = mock(async (_userId: string) => callerRoles.map((role) => ({ ...role, name: role.id })))
const hasPermission = mock((perms: string[], required: string) =>
  perms.includes(required),
)
mock.module('../../services/auth/auth.service', () => ({
  hasPermission,
}))
mock.module('../../services/auth/permissions.service', () => ({
  getPermissions,
  getRoles,
}))

const createSession = mock(async (userId: string, _attrs: unknown) => ({
  id: `session-${userId}`,
}))
mock.module('../../lucia', () => ({
  lucia: { createSession },
}))

const sendMail = mock(async (_opts: unknown) => undefined)
mock.module('../../services/email/mailer.service', () => ({ sendMail }))

const updateUserAlias = mock(
  async (_userId: string, _alias: string) =>
    ({ success: true }) as { success: boolean; error?: string },
)
const isAliasAvailable = mock(
  async (_alias: string, _exceptUserId?: string) => true,
)
const updateUserKeys = mock(
  async (_userId: string, _signing: string, _encryption: string) => undefined,
)
const getUserIdentity = mock(async (_userId: string) => ({
  alias: 'testuser',
  handle: 'testuser@parchment.test',
}))
const updateUserDisplayProfile = mock(async (_userId: string, _patch: any) => ({
  id: TEST_USER.id,
  firstName: 'New',
}))
class KeysAlreadyRegistered extends Error {}
const insertUserWithRoles = mock(
  async (_tx: unknown, fields: { email: string }, _roleIds: string[]) => userRow({ id: 'new-user-id', email: fields.email }),
)
mock.module('../../services/user/user.service', () => ({
  insertUserWithRoles,
  updateUserAlias,
  isAliasAvailable,
  getUserHandle: mock(async () => null),
  updateUserKeys,
  KeysAlreadyRegistered,
  getUserIdentity,
  updateUserDisplayProfile,
}))

const emitUserProfile = mock(async (..._args: unknown[]) => undefined)
mock.module('../../services/realtime/emit', () => ({
  emit: { userProfile: emitUserProfile },
}))

const publish = mock((..._args: unknown[]) => undefined)
mock.module('../../services/realtime/event-bus.service', () => ({ publish }))

const resetUserIdentity = mock(async (_userId: string) => undefined)
mock.module('../../services/identity/identity-reset.service', () => ({ resetUserIdentity }))

const beginStepUp = mock(async (_userId: string, _opts?: unknown) => ({
  method: 'passkey' as const,
  options: { challenge: 'step-up-challenge' },
}))
const verifyStepUp = mock(
  async (_userId: string, proof: { code?: string }, _challenge?: string) =>
    proof.code === '12345678',
)
mock.module('../../services/auth/step-up.service', () => ({ beginStepUp, verifyStepUp }))

let deletionResult: 'deleted' | 'not-found' | 'last-admin' = 'deleted'
const deleteAccount = mock(async (_userId: string) => deletionResult)
mock.module('../../services/user/account-deletion.service', () => ({ deleteAccount }))

class RotationConflict extends Error {}
class RotationIncomplete extends Error {
  constructor(readonly missing: string[]) {
    super('missing')
  }
}
class RotationBlocked extends Error {}
const getUserKmVersion = mock(
  async (_userId: string) => 3 as number | null,
)
const commitRotation = mock(async (_input: any) => 4)
mock.module('../../services/identity/km-rotation.service', () => ({
  getUserKmVersion,
  commitRotation,
  RotationConflict,
  RotationIncomplete,
  RotationBlocked,
}))

const getOrCreateUserPreferences = mock(async (_userId: string) => ({
  language: 'en-US',
  unitSystem: 'metric',
}))
const updateUserPreferences = mock(async (_userId: string, updates: any) => ({
  language: updates.language ?? 'en-US',
  unitSystem: updates.unitSystem ?? 'metric',
}))
mock.module('../../services/user/user-preferences.service', () => ({
  getOrCreateUserPreferences,
  updateUserPreferences,
}))

const listPendingRevocations = mock(async (_userId: string) => ['peer@other.test'])
const flushPendingRevocations = mock(
  async (_userId: string, _items: unknown[]) => ({ sent: 1 }),
)
const discardPendingRevocation = mock(
  async (_userId: string, _handle: string) => true,
)
mock.module('../../services/federation/revocations.service', () => ({
  listPendingRevocations,
  flushPendingRevocations,
  discardPendingRevocation,
}))

mock.module('../../services/federation/federation.service', () => ({
  buildHandle: (alias: string) => `${alias}@parchment.test`,
  getServerDomain: () => 'parchment.test',
}))

const realHandle = await import('../../lib/federation/handle')
mock.module('../../lib/federation/handle', () => ({
  ...realHandle,
  isValidAlias: (alias: string) => /^[a-zA-Z0-9_]{3,30}$/.test(alias),
}))

mock.module('../../services/billing/subscription.service', () => ({
  getAdminUserSubscriptionInfo: mock(async () => ({ tier: 'free' })),
}))

mock.module('../../config', () => ({ billing: { enabled: true } }))
mock.module('../../config/origins.config', () => ({
  clientOrigin: 'https://app.parchment.test',
}))
mock.module('../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
}))
mock.module('../../lib/id', () => ({ generateId: () => 'new-user-id' }))
mock.module('../../middleware/auth.middleware', () => authMockModule())

const userController = (await import('./user.controller')).default
const app = createTestApp(userController)

beforeEach(() => {
  resetAuth()
  dbMock.reset()
  deletionResult = 'deleted'
  deleteAccount.mockClear()
  permissions = [PermissionId.USERS_UPDATE]
  callerRoles = [{ id: 'user' }]
  getPermissions.mockClear()
  publish.mockClear()
  getRoles.mockClear()
  createSession.mockClear()
  sendMail.mockClear()
  updateUserAlias.mockClear()
  updateUserAlias.mockImplementation(async () => ({ success: true }))
  updateUserKeys.mockClear()
  getUserIdentity.mockClear()
  updateUserDisplayProfile.mockClear()
  emitUserProfile.mockClear()
  resetUserIdentity.mockClear()
  getUserKmVersion.mockClear()
  getUserKmVersion.mockImplementation(async () => 3)
  commitRotation.mockClear()
  commitRotation.mockImplementation(async () => 4)
  getOrCreateUserPreferences.mockClear()
  updateUserPreferences.mockClear()
  insertUserWithRoles.mockClear()
  listPendingRevocations.mockClear()
  flushPendingRevocations.mockClear()
  discardPendingRevocation.mockClear()
})

describe('POST /users — invite privilege escalation guard', () => {
  const invite = { email: 'invitee@parchment.test' }

  test('an admin with USERS_UPDATE may grant any role', async () => {
    permissions = [PermissionId.USERS_UPDATE]
    dbMock.queueSelect([{ id: 'admin' }])

    const res = await req(app).post('/users', {
      body: { ...invite, roles: ['admin'] },
    })

    expect(res.status).toBe(200)
    expect(insertUserWithRoles.mock.calls[0][2]).toEqual(['admin'])
  })

  test('a caller without USERS_UPDATE may grant a role they hold', async () => {
    permissions = []
    callerRoles = [{ id: 'alpha' }]
    dbMock.queueSelect([{ id: 'alpha' }])

    const res = await req(app).post('/users', {
      body: { ...invite, roles: ['alpha'] },
    })

    expect(res.status).toBe(200)
  })

  test('a caller without USERS_UPDATE cannot grant a role above their own', async () => {
    permissions = []
    callerRoles = [{ id: 'alpha' }]

    const res = await req(app).post('/users', {
      body: { ...invite, roles: ['admin'] },
    })

    expect(res.status).toBe(403)
    expect(res.body.message).toContain('your own roles')
    expect(insertUserWithRoles).not.toHaveBeenCalled()
  })

  test('the default user role is always grantable', async () => {
    permissions = []
    callerRoles = []
    dbMock.queueSelect([{ id: 'user' }])

    const res = await req(app).post('/users', { body: invite })

    expect(res.status).toBe(200)
  })

  test('400s when a requested role does not exist', async () => {
    permissions = [PermissionId.USERS_UPDATE]
    dbMock.queueSelect([])

    const res = await req(app).post('/users', {
      body: { ...invite, roles: ['ghost'] },
    })

    expect(res.status).toBe(400)
    expect(res.body.message).toContain('invalid')
    expect(insertUserWithRoles).not.toHaveBeenCalled()
  })

  test('422s on a malformed email', async () => {
    const res = await req(app).post('/users', { body: { email: 'nope' } })

    expect(res.status).toBe(422)
  })

  test('rejects a caller without the create permission', async () => {
    setHasPermission(false)

    const res = await req(app).post('/users', { body: invite })

    expect(res.status).toBe(403)
  })

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).post('/users', { body: invite })

    expect(res.status).toBe(401)
  })
})

describe('POST /users — duplicate email', () => {
  test('409s on a unique violation rather than surfacing a 500', async () => {
    dbMock.queueSelect([{ id: 'user' }])
    insertUserWithRoles.mockImplementationOnce(async () => {
      throw Object.assign(new Error('duplicate key'), { code: '23505' })
    })

    const res = await req(app).post('/users', {
      body: { email: 'taken@parchment.test' },
    })

    expect(res.status).toBe(409)
    expect(res.body.message).toContain('already exists')
  })

  test('409s when the driver wraps the code under cause', async () => {
    dbMock.queueSelect([{ id: 'user' }])
    insertUserWithRoles.mockImplementationOnce(async () => {
      throw Object.assign(new Error('duplicate key'), { cause: { code: '23505' } })
    })

    const res = await req(app).post('/users', {
      body: { email: 'taken@parchment.test' },
    })

    expect(res.status).toBe(409)
  })
})

describe('POST /users/:id/impersonate', () => {
  test('is refused without the users:update permission', async () => {
    setHasPermission(false)

    const res = await req(app).post('/users/other-user/impersonate')

    expect(res.status).toBe(403)
    expect(createSession).not.toHaveBeenCalled()
  })

  for (const env of ['production', 'staging', undefined]) {
    test(`is refused outright when NODE_ENV is ${env ?? 'unset'}`, async () => {
      const previous = process.env.NODE_ENV
      if (env) process.env.NODE_ENV = env
      else delete process.env.NODE_ENV

      try {
        const res = await req(app).post('/users/other-user/impersonate')

        expect(res.status).toBe(403)
        expect(createSession).not.toHaveBeenCalled()
      } finally {
        process.env.NODE_ENV = previous
      }
    })
  }

  test('refuses self-impersonation', async () => {
    const res = await req(app).post(`/users/${TEST_USER.id}/impersonate`)

    expect(res.status).toBe(400)
    expect(createSession).not.toHaveBeenCalled()
  })

  test('404s for an unknown target', async () => {
    dbMock.queueSelect([])

    const res = await req(app).post('/users/ghost/impersonate')

    expect(res.status).toBe(404)
  })

  test('mints a session for the target outside production', async () => {
    dbMock.queueSelect([{ id: 'other-user', email: 'other@parchment.test' }])

    const res = await req(app).post('/users/other-user/impersonate')

    expect(res.status).toBe(200)
    expect(res.body.sessionId).toBe('session-other-user')
    expect(res.body.user.id).toBe('other-user')
  })
})

describe('PATCH /users/me/alias', () => {
  test('updates the alias and returns the federation handle', async () => {
    const res = await req(app).patch('/users/me/alias', { body: { alias: 'newalias' } })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      alias: 'newalias',
      handle: 'newalias@parchment.test',
    })
    expect(updateUserAlias).toHaveBeenCalledWith(TEST_USER.id, 'newalias')
  })

  test('400s on an alias that fails the format rules', async () => {
    const res = await req(app).patch('/users/me/alias', { body: { alias: 'ab' } })

    expect(res.status).toBe(400)
    expect(updateUserAlias).not.toHaveBeenCalled()
  })

  test('400s on an alias with disallowed characters', async () => {
    const res = await req(app).patch('/users/me/alias', {
      body: { alias: 'bad alias!' },
    })

    expect(res.status).toBe(400)
  })

  test('surfaces a service-level rejection (already taken)', async () => {
    updateUserAlias.mockResolvedValueOnce({
      success: false,
      error: 'Alias already taken',
    })

    const res = await req(app).patch('/users/me/alias', { body: { alias: 'taken' } })

    expect(res.status).toBe(400)
    expect(res.body.message).toBe('Alias already taken')
  })

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).patch('/users/me/alias', { body: { alias: 'x123' } })

    expect(res.status).toBe(401)
  })
})

describe('PATCH /users/me/profile', () => {
  test('clears a name sent as null and leaves unsent fields alone', async () => {
    const res = await req(app).patch('/users/me/profile', { body: { firstName: 'Ada', lastName: null } })
    expect(res.status).toBe(204)
    expect(updateUserDisplayProfile).toHaveBeenCalledWith(TEST_USER.id, { firstName: 'Ada', lastName: null })
  })
})

describe('GET /users/alias/check', () => {
  test('asks the service, exempting the caller’s own alias', async () => {
    isAliasAvailable.mockImplementationOnce(async () => false)

    const res = await req(app).get('/users/alias/check', {
      query: { alias: 'takenalias' },
    })

    expect(res.body).toEqual({ available: false })
    expect(isAliasAvailable).toHaveBeenCalledWith('takenalias', TEST_USER.id)
  })

  test('reports an invalid alias as unavailable without querying', async () => {
    const res = await req(app).get('/users/alias/check', { query: { alias: 'no' } })

    expect(res.body).toEqual({ available: false })
    expect(dbMock.selectCount).toBe(0)
  })
})

describe('PUT /users/me/keys', () => {
  test('stores both public keys', async () => {
    const res = await req(app).put('/users/me/keys', {
      body: { signingKey: 'sig-pub', encryptionKey: 'enc-pub' },
    })

    expect(res.status).toBe(204)
    expect(updateUserKeys).toHaveBeenCalledWith(TEST_USER.id, 'sig-pub', 'enc-pub')
  })

  test('409s instead of overwriting registered keys', async () => {
    updateUserKeys.mockImplementationOnce(async () => {
      throw new KeysAlreadyRegistered()
    })
    const res = await req(app).put('/users/me/keys', {
      body: { signingKey: 'sig-pub', encryptionKey: 'enc-pub' },
    })

    expect(res.status).toBe(409)
  })

  test('422s when a key is missing', async () => {
    const res = await req(app).put('/users/me/keys', {
      body: { signingKey: 'sig-pub' },
    })

    expect(res.status).toBe(422)
    expect(updateUserKeys).not.toHaveBeenCalled()
  })
})

describe('key rotation', () => {
  test('reports the current master-key version', async () => {
    const res = await req(app).get('/users/me/km-version')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ kmVersion: 3 })
  })

  test('404s when the user row is gone', async () => {
    getUserKmVersion.mockResolvedValueOnce(null)

    const res = await req(app).get('/users/me/km-version')

    expect(res.status).toBe(404)
  })

  test('commits a rotation and returns the new version', async () => {
    const res = await req(app).post('/users/me/km-version/commit', {
      body: {
        expectedCurrent: 3,
        signingKey: 'sig',
        encryptionKey: 'enc',
        blobs: [],
        collections: [],
        slots: [],
      },
    })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ kmVersion: 4 })
    expect(commitRotation.mock.calls[0][0]).toMatchObject({
      userId: TEST_USER.id,
      expectedCurrent: 3,
    })
  })

  test('409s when another device won the rotation race', async () => {
    // The commit is CAS-gated: on conflict nothing is written, so the winning
    // device's state stays intact.
    commitRotation.mockRejectedValueOnce(new RotationConflict('version moved'))

    const res = await req(app).post('/users/me/km-version/commit', {
      body: {
        expectedCurrent: 3,
        signingKey: 'sig',
        encryptionKey: 'enc',
        blobs: [],
        collections: [],
        slots: [],
      },
    })

    expect(res.status).toBe(409)
  })

  test('422s with the missing records when the commit would strand data', async () => {
    commitRotation.mockRejectedValueOnce(new RotationIncomplete(['route r1']))

    const res = await req(app).post('/users/me/km-version/commit', {
      body: { expectedCurrent: 3, signingKey: 'sig', encryptionKey: 'enc' },
    })

    expect(res.status).toBe(422)
    expect(res.body.missing).toEqual(['route r1'])
  })

  test('422s when rotation is blocked', async () => {
    commitRotation.mockRejectedValueOnce(new RotationBlocked('remote share'))

    const res = await req(app).post('/users/me/km-version/commit', {
      body: { expectedCurrent: 3, signingKey: 'sig', encryptionKey: 'enc' },
    })

    expect(res.status).toBe(422)
  })
})

describe('POST /users/me/identity/reset', () => {
  test('requires the literal confirmation string', async () => {
    const res = await req(app).post('/users/me/identity/reset', {
      body: { confirm: 'yes' },
    })

    expect(res.status).toBe(422)
    expect(resetUserIdentity).not.toHaveBeenCalled()
  })

  test('requires a confirmation at all', async () => {
    const res = await req(app).post('/users/me/identity/reset', { body: {} })

    expect(res.status).toBe(422)
    expect(resetUserIdentity).not.toHaveBeenCalled()
  })

  test('wipes the identity after a fresh step-up', async () => {
    const res = await req(app).post('/users/me/identity/reset', {
      body: { confirm: 'erase-all-my-data', code: '12345678' },
    })

    expect(res.status).toBe(204)
    expect(resetUserIdentity).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('refuses without a valid step-up', async () => {
    const res = await req(app).post('/users/me/identity/reset', {
      body: { confirm: 'erase-all-my-data', code: '00000000' },
    })

    expect(res.status).toBe(403)
    expect(resetUserIdentity).not.toHaveBeenCalled()
  })

  test('step-up stores the passkey challenge for the reset to check', async () => {
    const res = await req(app).post('/users/me/identity/reset/step-up', {
      body: {},
    })

    expect(res.status).toBe(200)
    expect(beginStepUp).toHaveBeenCalledWith(
      TEST_USER.id,
      expect.objectContaining({ preferEmail: false }),
    )
    expect(res.headers.get('set-cookie')).toContain('step_up_challenge=step-up-challenge')
  })

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).post('/users/me/identity/reset', {
      body: { confirm: 'erase-all-my-data' },
    })

    expect(res.status).toBe(401)
    expect(resetUserIdentity).not.toHaveBeenCalled()
  })
})

describe('DELETE /users/me', () => {
  test('deletes the account after a fresh step-up', async () => {
    const res = await req(app).delete('/users/me', {
      body: { confirm: 'delete-my-account', code: '12345678' },
    })

    expect(res.status).toBe(204)
    expect(deleteAccount).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('refuses without a valid step-up', async () => {
    const res = await req(app).delete('/users/me', {
      body: { confirm: 'delete-my-account', code: '00000000' },
    })

    expect(res.status).toBe(403)
    expect(deleteAccount).not.toHaveBeenCalled()
  })

  test('requires the literal confirmation string', async () => {
    const res = await req(app).delete('/users/me', { body: { confirm: 'yes', code: '12345678' } })

    expect(res.status).toBe(422)
    expect(deleteAccount).not.toHaveBeenCalled()
  })

  test('tells the only admin to hand over first', async () => {
    deletionResult = 'last-admin'

    const res = await req(app).delete('/users/me', {
      body: { confirm: 'delete-my-account', code: '12345678' },
    })

    expect(res.status).toBe(409)
  })

  test('its step-up sets the passkey challenge cookie', async () => {
    const res = await req(app).post('/users/me/delete/step-up', { body: { method: 'email' } })

    expect(res.status).toBe(200)
    expect(beginStepUp).toHaveBeenCalledWith(TEST_USER.id, expect.objectContaining({ preferEmail: true }))
  })
})

describe('pending revocations', () => {
  test('lists peers awaiting a revoke', async () => {
    const res = await req(app).get('/users/me/revocations/pending')

    expect(res.status).toBe(200)
    expect(listPendingRevocations).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('delivers client-signed revoke envelopes', async () => {
    const items = [
      {
        peerHandle: 'peer@other.test',
        signature: 'sig',
        nonce: 'nonce',
        timestamp: '2026-01-01T00:00:00Z',
      },
    ]

    const res = await req(app).post('/users/me/revocations/flush', {
      body: { items },
    })

    expect(res.status).toBe(200)
    expect(flushPendingRevocations).toHaveBeenCalledWith(TEST_USER.id, items)
  })

  test('flush 422s without the signed envelopes — the server cannot sign', async () => {
    const res = await req(app).post('/users/me/revocations/flush', { body: {} })

    expect(res.status).toBe(422)
    expect(flushPendingRevocations).not.toHaveBeenCalled()
  })

  test('discards a single pending revocation', async () => {
    const res = await req(app).delete('/users/me/revocations/pending/peer@other.test')

    expect(res.status).toBeLessThan(400)
    expect(discardPendingRevocation).toHaveBeenCalled()
  })

  test('all three reject an unauthenticated caller', async () => {
    setAuthUser(null)

    expect((await req(app).get('/users/me/revocations/pending')).status).toBe(401)
    expect((await req(app).post('/users/me/revocations/flush')).status).toBe(401)
  })
})

describe('preferences', () => {
  test('returns language and unit system', async () => {
    const res = await req(app).get('/users/me/preferences')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      language: 'en-US',
      unitSystem: 'metric',
      navigation: {},
      ask: DEFAULT_ASK_PREFERENCES,
      app: {},
    })
  })

  test('passes app sections through and strips unknown ones', async () => {
    const theme = { accentColor: 'teal', radius: 0.5 }
    const res = await req(app).put('/users/me/preferences', {
      body: { app: { theme, sidebar: { width: 300 } } },
    })

    expect(res.status).toBe(200)
    expect(updateUserPreferences).toHaveBeenCalledWith(TEST_USER.id, { app: { theme } })
  })

  test('passes a navigation patch through', async () => {
    const navigation = {
      excludedModes: ['driving'],
      routing: { general: { ferries: 0 }, mode: { transit: { maxTransfers: 1 } } },
    }
    const res = await req(app).put('/users/me/preferences', { body: { navigation } })

    expect(res.status).toBe(200)
    expect(updateUserPreferences).toHaveBeenCalledWith(TEST_USER.id, { navigation })
  })

  test('422s on an unknown excluded mode', async () => {
    const res = await req(app).put('/users/me/preferences', {
      body: { navigation: { excludedModes: ['walking'] } },
    })

    expect(res.status).toBe(422)
    expect(updateUserPreferences).not.toHaveBeenCalled()
  })

  test('422s on an oversized settings blob', async () => {
    const speech = Object.fromEntries(Array.from({ length: 65 }, (_, i) => [`k${i}`, i]))
    const res = await req(app).put('/users/me/preferences', { body: { navigation: { speech } } })

    expect(res.status).toBe(422)
    expect(updateUserPreferences).not.toHaveBeenCalled()
  })

  test('strips unknown navigation sections', async () => {
    await req(app).put('/users/me/preferences', {
      body: { navigation: { theme: 'dark', sortPreference: null } },
    })

    expect(updateUserPreferences).toHaveBeenCalledWith(TEST_USER.id, {
      navigation: { sortPreference: null },
    })
  })

  test("pushes a change to the user's other clients, tagged with its origin", async () => {
    const res = await req(app).put('/users/me/preferences', {
      body: { unitSystem: 'imperial', origin: 'tab-1' },
    })

    expect(res.status).toBe(200)
    expect(updateUserPreferences).toHaveBeenCalledWith(TEST_USER.id, { unitSystem: 'imperial' })
    expect(publish).toHaveBeenCalledWith(
      'preferences:updated',
      { ...res.body, origin: 'tab-1' },
      { localUserIds: [TEST_USER.id], remoteHandles: [] },
    )
  })

  test('updates only the supplied fields', async () => {
    const res = await req(app).put('/users/me/preferences', {
      body: { unitSystem: 'imperial' },
    })

    expect(res.status).toBe(200)
    expect(updateUserPreferences).toHaveBeenCalledWith(TEST_USER.id, {
      unitSystem: 'imperial',
    })
  })

  test('an empty patch reads back current preferences without writing', async () => {
    const res = await req(app).put('/users/me/preferences', { body: {} })

    expect(res.status).toBe(200)
    expect(updateUserPreferences).not.toHaveBeenCalled()
    expect(publish).not.toHaveBeenCalled()
    expect(getOrCreateUserPreferences).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('422s on an unsupported language', async () => {
    const res = await req(app).put('/users/me/preferences', {
      body: { language: 'xx-XX' },
    })

    expect(res.status).toBe(422)
    expect(updateUserPreferences).not.toHaveBeenCalled()
  })

  test('422s on an unknown unit system', async () => {
    const res = await req(app).put('/users/me/preferences', {
      body: { unitSystem: 'furlongs' },
    })

    expect(res.status).toBe(422)
    expect(updateUserPreferences).not.toHaveBeenCalled()
  })
})

describe('POST /users/me/onboarding/complete', () => {
  test('stamps the completion time and broadcasts it', async () => {
    const res = await req(app).post('/users/me/onboarding/complete')

    expect(res.status).toBe(200)
    expect(res.body.onboardingCompletedAt).toBeDefined()
    expect((dbMock.updated[0] as any).onboardingCompletedAt).toBeInstanceOf(Date)
    expect(emitUserProfile).toHaveBeenCalled()
  })

  test('rejects an unauthenticated caller', async () => {
    setAuthUser(null)

    const res = await req(app).post('/users/me/onboarding/complete')

    expect(res.status).toBe(401)
    expect(dbMock.updateCount).toBe(0)
  })
})

describe('GET /users/me/identity', () => {
  test('returns the caller’s federation identity', async () => {
    const res = await req(app).get('/users/me/identity')

    expect(res.status).toBe(200)
    expect(getUserIdentity).toHaveBeenCalledWith(TEST_USER.id)
  })
})

describe('admin role and permission routes', () => {
  test('listing roles requires the roles:read permission', async () => {
    setHasPermission(false)

    const res = await req(app).get('/users/roles')

    expect(res.status).toBe(403)
  })

  test('lists roles for a permitted caller', async () => {
    dbMock.queueSelect([{ id: 'user' }, { id: 'admin' }])

    const res = await req(app).get('/users/roles')

    expect(res.status).toBe(200)
    expect(res.body).toHaveLength(2)
  })

  test('listing permissions requires the permissions:read permission', async () => {
    setHasPermission(false)

    const res = await req(app).get('/users/permissions')

    expect(res.status).toBe(403)
  })

  test('role detail joins its permissions and assigned users', async () => {
    dbMock.queueSelect([{ id: 'editor', name: 'Editor', isDefault: false }])
    dbMock.queueSelect([{ id: 'users:read', name: 'Read users', isDefault: false }])
    dbMock.queueSelect([{ id: 'u1', email: 'a@b.c' }])

    const res = await req(app).get('/users/roles/editor')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      id: 'editor',
      name: 'Editor',
      isDefault: false,
      permissions: [{ id: 'users:read', name: 'Read users', isDefault: false }],
      users: [{ id: 'u1', email: 'a@b.c' }],
    })
    expect(dbMock.selectCount).toBe(3)
  })

  test('role detail is a 404 for an unknown role', async () => {
    dbMock.queueSelect([])

    const res = await req(app).get('/users/roles/nope')

    expect(res.status).toBe(404)
    expect(dbMock.selectCount).toBe(1)
  })

  test('creating a role refuses a taken id before writing', async () => {
    dbMock.queueSelect([{ id: 'editor' }])

    const res = await req(app).post('/users/roles', { body: { id: 'editor', name: 'Editor' } })

    expect(res.status).toBe(409)
    expect(dbMock.insertCount).toBe(0)
  })

  test('creating a role refuses unknown permission ids', async () => {
    dbMock.queueSelect([])
    dbMock.queueSelect([{ id: 'users:read' }])

    const res = await req(app).post('/users/roles', {
      body: { id: 'editor', name: 'Editor', permissions: ['users:read', 'made:up'] },
    })

    expect(res.status).toBe(400)
    expect(dbMock.insertCount).toBe(0)
  })

  test('creating a role inserts it and then its permissions', async () => {
    dbMock.queueSelect([])
    dbMock.queueSelect([{ id: 'users:read' }])
    dbMock.setReturningRows([{ id: 'editor', name: 'Editor' }])

    const res = await req(app).post('/users/roles', {
      body: { id: 'editor', name: 'Editor', permissions: ['users:read'] },
    })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ id: 'editor', name: 'Editor' })
    expect(dbMock.inserted).toEqual([
      { id: 'editor', name: 'Editor', description: '', isDefault: false },
      [{ roleId: 'editor', permissionId: 'users:read', isDefault: false }],
    ])
  })

  test('renaming a role writes only the fields sent', async () => {
    dbMock.queueSelect([{ id: 'editor', isDefault: false }])
    dbMock.setReturningRows([{ id: 'editor', name: 'Writer' }])

    const res = await req(app).patch('/users/roles/editor', { body: { name: 'Writer' } })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ id: 'editor', name: 'Writer' })
    expect(dbMock.updated).toEqual([{ name: 'Writer' }])
  })

  test('default roles cannot be renamed, deleted or re-permissioned', async () => {
    dbMock.setSelectRows([{ id: 'user', isDefault: true }])

    expect((await req(app).patch('/users/roles/user', { body: { name: 'x' } })).status).toBe(403)
    expect((await req(app).delete('/users/roles/user')).status).toBe(403)
    expect(
      (await req(app).put('/users/roles/user/permissions', { body: { permissions: [] } })).status,
    ).toBe(403)
    expect(dbMock.updateCount).toBe(0)
    expect(dbMock.deleteCount).toBe(0)
  })

  test('deleting a role clears its assignments and permissions first', async () => {
    dbMock.queueSelect([{ id: 'editor', isDefault: false }])

    const res = await req(app).delete('/users/roles/editor')

    expect(res.status).toBe(204)
    expect(dbMock.deleteCount).toBe(3)
  })

  test('replacing role permissions validates, clears, then grants', async () => {
    dbMock.queueSelect([{ id: 'editor', isDefault: false }])
    dbMock.queueSelect([{ id: 'users:read' }])

    const res = await req(app).put('/users/roles/editor/permissions', {
      body: { permissions: ['users:read'] },
    })

    expect(res.status).toBe(204)
    expect(res.body).toBe('')
    expect(dbMock.deleteCount).toBe(1)
    expect(dbMock.inserted).toEqual([
      [{ roleId: 'editor', permissionId: 'users:read', isDefault: false }],
    ])
  })

  test('replacing role permissions refuses unknown ids without clearing', async () => {
    dbMock.queueSelect([{ id: 'editor', isDefault: false }])
    dbMock.queueSelect([])

    const res = await req(app).put('/users/roles/editor/permissions', {
      body: { permissions: ['made:up'] },
    })

    expect(res.status).toBe(400)
    expect(dbMock.deleteCount).toBe(0)
  })

  test('permission detail lists the roles that hold it', async () => {
    dbMock.queueSelect([{ id: 'users:read', name: 'Read users' }])
    dbMock.queueSelect([{ id: 'admin', name: 'Admin', description: '', isDefault: true }])

    const res = await req(app).get('/users/permissions/users:read')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      id: 'users:read',
      name: 'Read users',
      roles: [{ id: 'admin', name: 'Admin', description: '', isDefault: true }],
    })
  })

  test('permission detail is a 404 for an unknown permission', async () => {
    dbMock.queueSelect([])

    expect((await req(app).get('/users/permissions/nope')).status).toBe(404)
  })

  test('admin routes reject an unauthenticated caller', async () => {
    setAuthUser(null)

    expect((await req(app).get('/users/roles')).status).toBe(401)
    expect((await req(app).get('/users/permissions')).status).toBe(401)
    expect((await req(app).get('/users')).status).toBe(401)
  })
})

describe('admin user routes', () => {
  test('lists a page of users with their session counts', async () => {
    dbMock.queueSelect([{ total: 2 }])
    dbMock.queueSelect([
      { id: 'u1', email: 'a@parchment.test', roles: [{ id: 'user', name: 'User' }] },
      { id: 'u2', email: 'b@parchment.test', roles: [] },
    ])
    dbMock.queueSelect([{ userId: 'u1', sessionCount: '3' }])

    const res = await req(app).get('/users', { query: { page: 2, limit: 10 } })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      data: [
        { id: 'u1', email: 'a@parchment.test', roles: [{ id: 'user', name: 'User' }], sessionCount: 3 },
        { id: 'u2', email: 'b@parchment.test', roles: [], sessionCount: 0 },
      ],
      total: 2,
      page: 2,
      limit: 10,
    })
  })

  test('an empty page skips the session count query', async () => {
    dbMock.queueSelect([{ total: 0 }])
    dbMock.queueSelect([])

    const res = await req(app).get('/users')

    expect(res.body).toEqual({ data: [], total: 0, page: 1, limit: 25 })
    expect(dbMock.selectCount).toBe(2)
  })

  test('user detail joins roles, permissions and the session count', async () => {
    dbMock.queueSelect([{ id: 'u1', email: 'a@parchment.test' }])
    dbMock.queueSelect([{ id: 'user', name: 'User', description: null }])
    dbMock.queueSelect([{ id: 'places:read', name: 'Read places' }])
    dbMock.queueSelect([{ count: 2 }])

    const res = await req(app).get('/users/u1')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      id: 'u1',
      email: 'a@parchment.test',
      roles: [{ id: 'user', name: 'User', description: null }],
      permissions: [{ id: 'places:read', name: 'Read places' }],
      sessionCount: 2,
    })
  })

  test('user detail is a 404 for an unknown user', async () => {
    dbMock.queueSelect([])

    const res = await req(app).get('/users/ghost')

    expect(res.status).toBe(404)
    expect(dbMock.selectCount).toBe(1)
  })

  test('billing returns what the subscription service reports', async () => {
    const res = await req(app).get('/users/u1/billing')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ tier: 'free' })
  })

  test('updating a user writes the fields sent and replaces their roles', async () => {
    dbMock.queueSelect([{ id: 'u1' }])
    dbMock.queueSelect([{ id: 'user' }, { id: 'alpha' }])
    dbMock.queueSelect([{ userId: 'other-admin' }])
    dbMock.queueSelect([userRow({ id: 'u1', email: 'u1@parchment.test', firstName: 'New' })])
    dbMock.queueSelect([{ id: 'user', name: 'User' }])

    const res = await req(app).patch('/users/u1', {
      body: { firstName: 'New', roles: ['user', 'alpha'] },
    })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      id: 'u1',
      email: 'u1@parchment.test',
      firstName: 'New',
      lastName: null,
      alias: null,
      picture: null,
      createdAt: null,
      onboardingCompletedAt: null,
      roles: [{ id: 'user', name: 'User' }],
    })
    expect(dbMock.updated).toEqual([{ firstName: 'New' }])
    expect(dbMock.deleteCount).toBe(1)
    expect(dbMock.inserted).toEqual([
      [
        { userId: 'u1', roleId: 'user' },
        { userId: 'u1', roleId: 'alpha' },
      ],
    ])
  })

  test('updating an unknown user is a 404', async () => {
    dbMock.queueSelect([])

    const res = await req(app).patch('/users/ghost', { body: { firstName: 'x' } })

    expect(res.status).toBe(404)
    expect(dbMock.updateCount).toBe(0)
  })

  test('updating refuses role ids that do not exist', async () => {
    dbMock.queueSelect([{ id: 'u1' }])
    dbMock.queueSelect([{ id: 'user' }])

    const res = await req(app).patch('/users/u1', {
      body: { roles: ['user', 'made-up'] },
    })

    expect(res.status).toBe(400)
    expect(dbMock.updateCount).toBe(0)
  })

  test('taking admin from the last admin is refused without changing anything', async () => {
    dbMock.queueSelect([{ id: 'u1' }])
    dbMock.queueSelect([{ id: 'user' }])
    dbMock.queueSelect([{ userId: 'u1' }])

    const res = await req(app).patch('/users/u1', {
      body: { firstName: 'New', roles: ['user'] },
    })

    expect(res.status).toBe(400)
    expect(dbMock.updateCount).toBe(0)
    expect(dbMock.deleteCount).toBe(0)
    expect(dbMock.insertCount).toBe(0)
  })

  test('taking admin from one of two admins goes through', async () => {
    dbMock.queueSelect([{ id: 'u1' }])
    dbMock.queueSelect([{ id: 'user' }])
    dbMock.queueSelect([{ userId: 'u1' }, { userId: 'u2' }])
    dbMock.queueSelect([userRow({ id: 'u1', email: 'u1@parchment.test' })])
    dbMock.queueSelect([{ id: 'user', name: 'User' }])

    const res = await req(app).patch('/users/u1', { body: { roles: ['user'] } })

    expect(res.status).toBe(200)
    expect(dbMock.updateCount).toBe(0)
    expect(dbMock.inserted).toEqual([[{ userId: 'u1', roleId: 'user' }]])
  })

  test('deleting a user deletes their account', async () => {
    const res = await req(app).delete('/users/u1')

    expect(res.status).toBe(204)
    expect(deleteAccount).toHaveBeenCalledWith('u1')
  })

  test('deleting yourself is refused', async () => {
    const res = await req(app).delete(`/users/${TEST_USER.id}`)

    expect(res.status).toBe(400)
    expect(deleteAccount).not.toHaveBeenCalled()
  })

  test('deleting an unknown user is a 404', async () => {
    deletionResult = 'not-found'

    const res = await req(app).delete('/users/ghost')

    expect(res.status).toBe(404)
  })

  test('deleting the last admin is refused', async () => {
    deletionResult = 'last-admin'

    const res = await req(app).delete('/users/u1')

    expect(res.status).toBe(400)
  })

  test('inviting a user creates the account in one transaction, then emails them', async () => {
    dbMock.queueSelect([{ id: 'user' }])
    callerRoles = [{ id: 'user' }]

    const res = await req(app).post('/users', {
      body: { email: 'new@parchment.test', firstName: 'New' },
    })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      id: 'new-user-id',
      email: 'new@parchment.test',
      firstName: null,
      lastName: null,
      alias: null,
      picture: null,
      createdAt: null,
      onboardingCompletedAt: null,
      roles: [{ id: 'user', name: 'user' }],
    })
    expect(insertUserWithRoles).toHaveBeenCalledWith(
      dbMock.db,
      { email: 'new@parchment.test', firstName: 'New' },
      ['user'],
    )
    expect(sendMail.mock.calls[0][0]).toMatchObject({
      to: 'new@parchment.test',
      template: 'invitation',
      data: { appUrl: 'https://app.parchment.test/signin?email=new%40parchment.test' },
    })
  })

  test('sends no invitation when creating the account fails', async () => {
    dbMock.queueSelect([{ id: 'user' }])
    insertUserWithRoles.mockImplementationOnce(async () => {
      throw new Error('collection insert failed')
    })

    const res = await req(app).post('/users', { body: { email: 'new@parchment.test' } })

    expect(res.status).toBe(500)
    expect(sendMail).not.toHaveBeenCalled()
  })
})
