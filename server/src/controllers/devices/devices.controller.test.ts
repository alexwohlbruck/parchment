import { describe, test, expect, mock, beforeEach } from 'bun:test'
import {
  authMockModule,
  resetAuth,
  setAuthScopes,
  setAuthUser,
  TEST_SESSION,
  TEST_USER,
} from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'

const row = (id: string, isPrimary: boolean, sessionId = TEST_SESSION.id) => ({
  userId: TEST_USER.id,
  id,
  sessionId,
  platform: 'ios',
  formFactor: 'phone',
  appVersion: '1.0',
  osVersion: '18.0',
  encryptedInfo: null,
  encryptedLocation: null,
  locationNonce: null,
  locationUpdatedAt: null,
  isPrimary,
  lastSeenAt: null,
  createdAt: new Date(0),
  updatedAt: new Date(0),
})

let current: ReturnType<typeof row> | null = row('phone-0001', true)
const registerDevice = mock(async () => ({ row: row('ipad-00001', false), becamePrimary: false }))
const makePrimary = mock(async (): Promise<ReturnType<typeof row> | null> => current)
const refreshPrimary = mock(async () => undefined)
const savePushToken = mock(async (..._args: unknown[]) => undefined)

mock.module('../../services/devices/devices.service', () => ({
  registerDevice,
  makePrimary,
  primaryDevice: async () => row('phone-0001', true, 'other-session'),
  listDevices: async () => [row('phone-0001', true, 'other-session'), row('ipad-00001', false)],
  deviceForSession: async () => current,
  removeDevice: async (_userId: string, id: string) => id === 'phone-0001',
  removeCurrentDevice: async () => true,
  reportLocation: async (_u: string, _s: string, _c: string, nonce: string) =>
    nonce === 'old' ? 'replayed' : 'stored',
  toDevice: (r: ReturnType<typeof row>, sessionId?: string) => ({
    id: r.id,
    isPrimary: r.isPrimary,
    isCurrent: r.sessionId === sessionId,
  }),
}))
mock.module('../../services/location/location-request.service', () => ({
  locateDevice: async () => null,
  refreshPrimary,
}))
mock.module('../../services/push/push.service', () => ({
  pushAvailability: () => ({ ios: true, android: false }),
}))
mock.module('../../services/push/push-tokens.service', () => ({
  savePushToken,
  deletePushToken: async () => undefined,
}))
mock.module('../../middleware/auth.middleware', () => authMockModule())

const app = createTestApp((await import('./devices.controller')).default)

const registration = { deviceId: 'ipad-00001', platform: 'ios', formFactor: 'tablet' }

beforeEach(() => {
  resetAuth()
  current = row('phone-0001', true)
  refreshPrimary.mockClear()
  savePushToken.mockClear()
})

describe('who is a device', () => {
  test('signed-out callers are refused', async () => {
    setAuthUser(null)
    expect((await req(app).get('/devices')).status).toBe(401)
  })

  test('API keys are never devices', async () => {
    setAuthScopes(['location:read'])
    expect((await req(app).post('/devices', { body: registration })).status).toBe(403)
  })
})

describe('POST /devices', () => {
  test('returns the device and who the primary is', async () => {
    const res = await req(app).post('/devices', { body: registration })
    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      device: { id: 'ipad-00001', isPrimary: false, isCurrent: true },
      primaryDeviceId: 'phone-0001',
    })
  })

  test('rejects a desktop platform', async () => {
    const res = await req(app).post('/devices', { body: { ...registration, platform: 'web' } })
    expect(res.status).toBe(422)
  })
})

describe('GET /devices', () => {
  test('lists devices with the primary and push availability', async () => {
    const res = await req(app).get('/devices')
    expect(res.body.primaryDeviceId).toBe('phone-0001')
    expect(res.body.push).toEqual({ ios: true, android: false })
    expect(res.body.devices.map((d: { isCurrent: boolean }) => d.isCurrent)).toEqual([false, true])
  })
})

describe('POST /devices/current/primary', () => {
  test('asks the new primary for a fix', async () => {
    const res = await req(app).post('/devices/current/primary')
    expect(res.status).toBe(200)
    expect(refreshPrimary).toHaveBeenCalledWith(TEST_USER.id)
  })

  test('404s a session that is not a device', async () => {
    current = null
    expect((await req(app).post('/devices/current/primary')).status).toBe(404)
    expect(refreshPrimary).not.toHaveBeenCalled()
  })
})

describe('reports and tokens', () => {
  test('an older report is a conflict', async () => {
    const res = await req(app).post('/devices/current/location', {
      body: { encryptedLocation: 'c', nonce: 'old' },
    })
    expect(res.status).toBe(409)
  })

  test('a push token is saved with the caller\'s language', async () => {
    const res = await req(app).put('/devices/current/push-tokens', {
      body: { kind: 'apns-location', token: 'tok', environment: 'sandbox', capabilities: ['locate'] },
      headers: { 'accept-language': 'es-ES' },
    })
    expect(res.status).toBe(204)
    expect(savePushToken).toHaveBeenCalledWith(TEST_USER.id, 'phone-0001', {
      kind: 'apns-location',
      token: 'tok',
      environment: 'sandbox',
      capabilities: ['locate'],
      locale: 'es-ES',
    })
  })

  test('an unknown capability is refused', async () => {
    const res = await req(app).put('/devices/current/push-tokens', {
      body: { kind: 'fcm', token: 'tok', capabilities: ['track'] },
    })
    expect(res.status).toBe(422)
  })
})

describe('DELETE /devices/:id', () => {
  test('404s a device the user does not have', async () => {
    expect((await req(app).delete('/devices/unknown-0001')).status).toBe(404)
    expect((await req(app).delete('/devices/phone-0001')).status).toBe(204)
  })
})
