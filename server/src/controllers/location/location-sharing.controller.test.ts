/**
 * Endpoint tests for the E2EE location controller.
 *
 * The broadcast route carries the security-critical rule: a ciphertext row is
 * stored only when the recipient is an accepted friend AND the caller has
 * explicitly enabled sharing with them. Without both gates an authenticated
 * user could fan rows out to arbitrary handles and use realtime delivery as a
 * presence oracle, so each gate is asserted independently below — including
 * that a rejected item never reaches the store.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import {
  authMockModule,
  setAuthUser,
  setHasPermission,
  resetAuth,
  TEST_USER,
} from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'

const isFriend = mock(async (_userId: string, _handle: string) => true)

const getLocationSharingConfigs = mock(async (_userId: string) => [
  { friendHandle: 'alice@peer.test', enabled: true },
])
const setLocationSharingConfig = mock(
  async (
    _userId: string,
    handle: string,
    patch: { enabled?: boolean; expiresAt?: Date | null },
  ) => ({
    friendHandle: handle,
    enabled: patch.enabled ?? false,
  }),
)
const disableLocationSharing = mock(async (_userId: string, _handle: string) => true)
type ConfigRow = { enabled: boolean; expiresAt: Date | null }
const getLocationSharingConfigForFriend = mock(
  async (_userId: string, _handle: string) =>
    ({ enabled: true, expiresAt: null }) as ConfigRow | null,
)
const storeEncryptedLocation = mock(
  async (_userId: string, _handle: string, _cipher: string, _nonce: string) => ({
    stored: true,
  }),
)
const getEncryptedLocationsFromFriends = mock(async (_userId: string) => [
  {
    id: 'loc-1',
    userId: 'friend-1',
    senderHandle: 'alice@peer.test',
    encryptedLocation: 'cipher',
    nonce: 'nonce',
    updatedAt: new Date('2026-01-01T00:00:00Z'),
  },
])

const acceptedFriendHandles = async (userId: string, handles: string[]) => {
  const friends = new Set<string>()
  for (const handle of handles) if (await isFriend(userId, handle)) friends.add(handle)
  return friends
}
const locationSharingConfigsForFriends = async (userId: string, handles: string[]) => {
  const configs = new Map<string, ConfigRow>()
  for (const handle of handles) {
    const config = await getLocationSharingConfigForFriend(userId, handle)
    if (config) configs.set(handle, config)
  }
  return configs
}
const idleSweep = { dueBy: () => undefined }

mock.module('../../services/friends/friendships.service', () => ({
  isFriend,
  acceptedFriendHandles,
}))
mock.module('../../services/location/location-sweep.service', () => ({
  LOCATION_RETENTION_MS: 24 * 60 * 60 * 1000,
  shareExpirySweep: idleSweep,
  staleLocationSweep: idleSweep,
}))
mock.module('../../services/federation/federation.service', () => ({
  isLocalHandle: (handle: string) => !handle.toLowerCase().endsWith('@remote.test'),
  buildHandle: (alias: string) => `${alias}@parchment.test`,
}))

type DeviceStub = { id: string; userId: string; isPrimary: boolean } | null
const PRIMARY: DeviceStub = { id: 'phone', userId: TEST_USER.id, isPrimary: true }
const deviceForSession = mock(async (_sessionId: string): Promise<DeviceStub> => PRIMARY)
let userPrimary: DeviceStub = PRIMARY
mock.module('../../services/devices/devices.service', () => ({
  deviceForSession,
  primaryDevice: async () => userPrimary,
  touchLastSeen: mock(async () => undefined),
}))

let notifyOnLook = false
const setNotifyOnLook = mock(async (_userId: string, value: boolean) => value !== notifyOnLook)
mock.module('../../services/location/location-settings.service', () => ({
  getNotifyOnLook: async () => notifyOnLook,
  setNotifyOnLook,
}))

const admitsOnRequestAnswer = mock(
  (_sharer: string, _viewer: string, requestId: string | undefined) => requestId === 'open-request',
)
const requestFriendLocation = mock(async (..._args: unknown[]): Promise<unknown> => ({
  kind: 'answer',
  answer: { status: 'requested', requestId: 'r1', requestedAt: new Date(0), expiresAt: new Date(20_000) },
}))
const resolveRequest = mock(async (..._args: unknown[]): Promise<unknown> => null)
const refreshPrimary = mock(async (_userId: string) => undefined)
const notifySharesChanged = mock(async (_userId: string) => undefined)
mock.module('../../services/location/location-request.service', () => ({
  admitsOnRequestAnswer,
  requestFriendLocation,
  resolveRequest,
  refreshPrimary,
  notifySharesChanged,
  onRequestHoldSweep: idleSweep,
}))
mock.module('../../services/location/location-e2ee.service', () => ({
  getLocationSharingConfigs,
  setLocationSharingConfig,
  disableLocationSharing,
  getLocationSharingConfigForFriend,
  locationSharingConfigsForFriends,
  storeEncryptedLocation,
  getEncryptedLocationsFromFriends,
}))
mock.module('../../middleware/auth.middleware', () => authMockModule())

const location = (await import('./location-sharing.controller')).default
const app = createTestApp(location)

const broadcast = (handle: string) => ({
  forFriendHandle: handle,
  encryptedLocation: 'cipher',
  nonce: 'nonce-1',
})

beforeEach(() => {
  resetAuth()
  isFriend.mockClear()
  isFriend.mockImplementation(async () => true)
  getLocationSharingConfigs.mockClear()
  setLocationSharingConfig.mockClear()
  disableLocationSharing.mockClear()
  getLocationSharingConfigForFriend.mockClear()
  getLocationSharingConfigForFriend.mockImplementation(async () => ({
    enabled: true,
    expiresAt: null,
  }))
  storeEncryptedLocation.mockClear()
  storeEncryptedLocation.mockImplementation(async () => ({ stored: true }))
  getEncryptedLocationsFromFriends.mockClear()
  deviceForSession.mockImplementation(async () => PRIMARY)
  userPrimary = PRIMARY
  notifyOnLook = false
  requestFriendLocation.mockClear()
  refreshPrimary.mockClear()
  notifySharesChanged.mockClear()
})

describe('gating', () => {
  const routes = [
    ['get', '/location/e2ee/config'],
    ['post', '/location/e2ee/config'],
    ['delete', '/location/e2ee/config/alice@peer.test'],
    ['post', '/location/e2ee/update'],
    ['get', '/location/e2ee/friends'],
  ] as const

  for (const [method, path] of routes) {
    test(`${method.toUpperCase()} ${path} rejects an unauthenticated caller`, async () => {
      setAuthUser(null)

      const res = await req(app)[method](path, {
        body: { friendHandle: 'a@b.test', locations: [] },
      })

      expect(res.status).toBe(401)
    })

    test(`${method.toUpperCase()} ${path} rejects a caller without location:sharing`, async () => {
      setHasPermission(false)

      const res = await req(app)[method](path, {
        body: { friendHandle: 'a@b.test', locations: [] },
      })

      expect(res.status).toBe(403)
    })
  }
})

describe('GET /location/e2ee/config', () => {
  test('returns the caller’s sharing configuration', async () => {
    const res = await req(app).get('/location/e2ee/config')

    expect(res.status).toBe(200)
    expect(getLocationSharingConfigs).toHaveBeenCalledWith(TEST_USER.id)
    expect(res.body.configs).toHaveLength(1)
  })
})

describe('POST /location/e2ee/config', () => {
  test('enables sharing with a friend', async () => {
    const res = await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'alice@peer.test', enabled: true },
    })

    expect(res.status).toBe(200)
    expect(setLocationSharingConfig).toHaveBeenCalledWith(
      TEST_USER.id,
      'alice@peer.test',
      { enabled: true, expiresAt: null },
    )
  })

  test('shares until the requested time', async () => {
    const until = new Date(Date.now() + 60 * 60_000).toISOString()

    const res = await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'alice@peer.test', enabled: true, expiresAt: until },
    })

    expect(res.status).toBe(200)
    expect(setLocationSharingConfig.mock.calls[0][2]).toEqual({
      enabled: true,
      expiresAt: new Date(until),
    })
  })

  test('refuses an expiry that has already passed', async () => {
    const res = await req(app).post('/location/e2ee/config', {
      body: {
        friendHandle: 'alice@peer.test',
        enabled: true,
        expiresAt: new Date(Date.now() - 1000).toISOString(),
      },
    })

    expect(res.status).toBe(400)
    expect(setLocationSharingConfig).not.toHaveBeenCalled()
  })

  test('keeps the handle’s casing', async () => {
    await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'Alice@Peer.TEST', enabled: true },
    })

    expect(setLocationSharingConfig.mock.calls[0][1]).toBe('Alice@Peer.TEST')
  })

  test('refuses a handle that is not a friend', async () => {
    isFriend.mockImplementationOnce(async () => false)

    const res = await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'stranger@peer.test', enabled: true },
    })

    expect(res.status).toBe(404)
    expect(setLocationSharingConfig).not.toHaveBeenCalled()
  })

  test('refuses to share with a friend on another server', async () => {
    const res = await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'bob@remote.test', enabled: true },
    })

    expect(res.status).toBe(400)
    expect(setLocationSharingConfig).not.toHaveBeenCalled()
  })

  test('still lets sharing with a remote friend be turned off', async () => {
    const res = await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'bob@remote.test', enabled: false },
    })

    expect(res.status).toBe(200)
  })

  test('400s on a malformed handle', async () => {
    const res = await req(app).post('/location/e2ee/config', {
      body: { friendHandle: 'not a handle', enabled: true },
    })

    expect(res.status).toBe(400)
    expect(setLocationSharingConfig).not.toHaveBeenCalled()
  })

  test('422s without a friend handle', async () => {
    const res = await req(app).post('/location/e2ee/config', {
      body: { enabled: true },
    })

    expect(res.status).toBe(422)
    expect(setLocationSharingConfig).not.toHaveBeenCalled()
  })
})

describe('DELETE /location/e2ee/config/:friendHandle', () => {
  test('disables sharing and reports whether a row was removed', async () => {
    const res = await req(app).delete('/location/e2ee/config/alice@peer.test')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ deleted: true })
    expect(disableLocationSharing).toHaveBeenCalledWith(
      TEST_USER.id,
      'alice@peer.test',
    )
  })

  test('decodes a percent-encoded handle before matching', async () => {
    await req(app).delete('/location/e2ee/config/alice%40peer.test')

    expect(disableLocationSharing.mock.calls[0][1]).toBe('alice@peer.test')
  })

  test('keeps the handle’s casing', async () => {
    await req(app).delete('/location/e2ee/config/ALICE%40PEER.TEST')

    expect(disableLocationSharing.mock.calls[0][1]).toBe('ALICE@PEER.TEST')
  })
})

describe('POST /location/e2ee/update — authorization gates', () => {
  test('stores a location for an enabled friend', async () => {
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })

    expect(res.status).toBe(200)
    expect(res.body.results).toEqual([
      { friendHandle: 'alice@peer.test', stored: true },
    ])
    expect(storeEncryptedLocation).toHaveBeenCalledWith(
      TEST_USER.id,
      'alice@peer.test',
      'cipher',
      'nonce-1',
      TEST_USER.alias,
    )
  })

  test('refuses to store for a handle that is not a friend', async () => {
    isFriend.mockResolvedValueOnce(false)

    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('stranger@peer.test')] },
    })

    expect(res.body.results[0]).toEqual({
      friendHandle: 'stranger@peer.test',
      stored: false,
      reason: 'not-a-friend',
    })
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('refuses to store for a friend on another server', async () => {
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('bob@remote.test')] },
    })

    expect(res.body.results[0]).toMatchObject({ stored: false })
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('refuses to store when the caller has not enabled sharing', async () => {
    getLocationSharingConfigForFriend.mockResolvedValueOnce({
      enabled: false,
      expiresAt: null,
    })

    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })

    expect(res.body.results[0].reason).toBe('not-enabled')
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('refuses to store once the share has expired', async () => {
    getLocationSharingConfigForFriend.mockResolvedValueOnce({
      enabled: true,
      expiresAt: new Date(Date.now() - 1000),
    })

    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })

    expect(res.body.results[0].reason).toBe('expired')
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('refuses to store when no sharing config exists at all', async () => {
    getLocationSharingConfigForFriend.mockResolvedValueOnce(null)

    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })

    expect(res.body.results[0].reason).toBe('not-enabled')
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('reports a replayed nonce without storing', async () => {
    storeEncryptedLocation.mockResolvedValueOnce({ stored: false })

    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })

    expect(res.body.results[0].reason).toBe('replayed')
  })

  test('checks friendship with the handle as sent', async () => {
    await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('ALICE@PEER.TEST')] },
    })

    expect(isFriend.mock.calls[0][1]).toBe('ALICE@PEER.TEST')
  })
})

describe('POST /location/e2ee/update — batch behaviour', () => {
  test('rejects a batch larger than the friend cap', async () => {
    const res = await req(app).post('/location/e2ee/update', {
      body: {
        locations: Array.from({ length: 201 }, (_, i) => broadcast(`f${i}@peer.test`)),
      },
    })

    expect(res.status).toBe(422)
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('rejects an oversized ciphertext', async () => {
    const res = await req(app).post('/location/e2ee/update', {
      body: {
        locations: [
          { ...broadcast('alice@peer.test'), encryptedLocation: 'x'.repeat(20_000) },
        ],
      },
    })

    expect(res.status).toBe(422)
  })

  test('processes each item independently', async () => {
    isFriend.mockImplementation(async (_id, handle) => handle === 'alice@peer.test')

    const res = await req(app).post('/location/e2ee/update', {
      body: {
        locations: [
          broadcast('alice@peer.test'),
          broadcast('stranger@peer.test'),
          broadcast('alice@peer.test'),
        ],
      },
    })

    expect(res.status).toBe(200)
    expect(res.body.results.map((r: any) => r.stored)).toEqual([true, false, true])
  })

  test('a thrown error on one item does not fail the batch', async () => {
    storeEncryptedLocation
      .mockRejectedValueOnce(new Error('db down'))
      .mockResolvedValueOnce({ stored: true })

    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test'), broadcast('bob@peer.test')] },
    })

    expect(res.status).toBe(200)
    expect(res.body.results[0]).toEqual({
      friendHandle: 'alice@peer.test',
      stored: false,
      reason: 'error',
    })
    expect(res.body.results[1].stored).toBe(true)
  })

  test('accepts an empty batch', async () => {
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [] },
    })

    expect(res.status).toBe(200)
    expect(res.body.results).toEqual([])
  })

  test('422s when an item is missing its nonce', async () => {
    const res = await req(app).post('/location/e2ee/update', {
      body: {
        locations: [{ forFriendHandle: 'alice@peer.test', encryptedLocation: 'c' }],
      },
    })

    expect(res.status).toBe(422)
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })
})

describe('POST /location/e2ee/update — rate limiting', () => {
  test('429s past 60 broadcasts a minute', async () => {
    setAuthUser({ ...TEST_USER, id: 'broadcast-flood' })

    let last = { status: 200 } as { status: number }
    for (let i = 0; i < 61; i++) {
      last = await req(app).post('/location/e2ee/update', {
        body: { locations: [] },
      })
    }

    expect(last.status).toBe(429)
  })
})

describe('GET /location/e2ee/friends', () => {
  test('returns friends’ ciphertext with ISO timestamps', async () => {
    const res = await req(app).get('/location/e2ee/friends')

    expect(res.status).toBe(200)
    expect(res.body.locations[0]).toEqual({
      id: 'loc-1',
      fromUserId: 'friend-1',
      senderHandle: 'alice@peer.test',
      encryptedLocation: 'cipher',
      nonce: 'nonce',
      updatedAt: '2026-01-01T00:00:00.000Z',
    })
  })

  test('returns an empty list when no friend is sharing', async () => {
    getEncryptedLocationsFromFriends.mockResolvedValueOnce([])

    const res = await req(app).get('/location/e2ee/friends')

    expect(res.body.locations).toEqual([])
  })
})

describe('POST /location/e2ee/update — primary device', () => {
  test('refuses every item from a device that is not the primary', async () => {
    deviceForSession.mockImplementation(async () => ({ ...PRIMARY!, isPrimary: false }))
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test'), broadcast('bob@peer.test')] },
    })
    expect(res.body.results.map((r: { reason: string }) => r.reason)).toEqual([
      'not-primary',
      'not-primary',
    ])
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('refuses a session that is no device at all, such as the web', async () => {
    deviceForSession.mockImplementation(async () => null)
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })
    expect(res.body.results[0]).toEqual({
      friendHandle: 'alice@peer.test',
      stored: false,
      reason: 'not-primary',
    })
  })

  test('accepts a session that is no device while the user has no primary device', async () => {
    deviceForSession.mockImplementation(async () => null)
    userPrimary = null
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })
    expect(res.body.results[0].stored).toBe(true)
    expect(storeEncryptedLocation).toHaveBeenCalled()
  })
})

describe('POST /location/e2ee/update — on request only', () => {
  test('refuses an item that answers no open request', async () => {
    notifyOnLook = true
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [broadcast('alice@peer.test')] },
    })
    expect(res.body.results[0].reason).toBe('on-request')
    expect(storeEncryptedLocation).not.toHaveBeenCalled()
  })

  test('stores an item that names an open request from that friend', async () => {
    notifyOnLook = true
    const res = await req(app).post('/location/e2ee/update', {
      body: { locations: [{ ...broadcast('alice@peer.test'), requestId: 'open-request' }] },
    })
    expect(res.body.results[0].stored).toBe(true)
  })
})

describe('POST /location/e2ee/request', () => {
  test('passes the caller as the viewer and returns the answer', async () => {
    const res = await req(app).post('/location/e2ee/request', {
      body: { friendHandle: 'alice@parchment.test', reason: 'open' },
    })
    expect(res.status).toBe(200)
    expect(res.body.status).toBe('requested')
    expect(requestFriendLocation).toHaveBeenCalledWith(
      { id: TEST_USER.id, handle: 'testuser@parchment.test' },
      'alice@parchment.test',
      'open',
    )
  })

  test('answers 404 for anyone not sharing with the caller', async () => {
    requestFriendLocation.mockImplementationOnce(async () => ({ kind: 'not-found' }))
    const res = await req(app).post('/location/e2ee/request', {
      body: { friendHandle: 'stranger@parchment.test', reason: 'open' },
    })
    expect(res.status).toBe(404)
  })

  test('answers 429 with Retry-After over the per-viewer limit', async () => {
    requestFriendLocation.mockImplementationOnce(async () => ({ kind: 'viewer-limited', retryAfter: 42 }))
    const res = await req(app).post('/location/e2ee/request', {
      body: { friendHandle: 'alice@parchment.test', reason: 'live' },
    })
    expect(res.status).toBe(429)
    expect(res.headers.get('retry-after')).toBe('42')
  })

  test('rejects an unknown reason', async () => {
    const res = await req(app).post('/location/e2ee/request', {
      body: { friendHandle: 'alice@parchment.test', reason: 'peek' },
    })
    expect(res.status).toBe(422)
  })
})

describe('GET /location/e2ee/requests/:id', () => {
  test('404s a request the device may not resolve', async () => {
    const res = await req(app).get('/location/e2ee/requests/r1')
    expect(res.status).toBe(404)
  })

  test('returns what the request asks of this device', async () => {
    resolveRequest.mockImplementationOnce(async () => ({ kind: 'friend', viewers: ['a@x'], look: false }))
    const res = await req(app).get('/location/e2ee/requests/r1')
    expect(res.body).toEqual({ kind: 'friend', viewers: ['a@x'], look: false })
  })
})

describe('PUT /location/e2ee/settings', () => {
  test('turning notify-on-look off asks the primary for a fix', async () => {
    notifyOnLook = true
    const res = await req(app).put('/location/e2ee/settings', { body: { notifyOnLook: false } })
    expect(res.body).toEqual({ notifyOnLook: false })
    expect(refreshPrimary).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('turning it on sends nothing to the primary', async () => {
    await req(app).put('/location/e2ee/settings', { body: { notifyOnLook: true } })
    expect(setNotifyOnLook).toHaveBeenCalledWith(TEST_USER.id, true)
    expect(refreshPrimary).not.toHaveBeenCalled()
  })
})

describe('share changes', () => {
  test('setting a share tells the user\'s sessions and the primary', async () => {
    await req(app).post('/location/e2ee/config', { body: { friendHandle: 'alice@peer.test' } })
    expect(notifySharesChanged).toHaveBeenCalledWith(TEST_USER.id)
  })
})
