import { beforeEach, describe, expect, mock, test } from 'bun:test'
import { authMockModule, resetAuth, setAuthUser, TEST_SESSION, TEST_USER } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'
import type { DeviceTokenPoll, DeviceCodeDecision } from '../../services/auth/device-code.service'

const grant = { token: 'watch-token', expiresAt: new Date('2027-01-10T00:00:00Z'), sessionId: 'public-id' }
let poll: DeviceTokenPoll = { outcome: 'authorization_pending' }
let decision: DeviceCodeDecision = 'done'

const requestDeviceCode = mock(async () => ({
  deviceCode: 'pdc_secret',
  userCode: 'ABCDEF',
  verificationUri: 'https://map.parchment.app/link',
  interval: 5,
  expiresIn: 600,
}))
const approveDeviceCode = mock(async (_userId: string, _sessionId: string, _code: string) => decision)
const denyDeviceCode = mock(async (_code: string) => decision)

mock.module('../../services/auth/device-code.service', () => ({
  requestDeviceCode,
  pollDeviceCode: async () => poll,
  describeDeviceCode: async (code: string) =>
    code === 'ABCDEF' ? { platform: 'wearos', model: 'Pixel Watch 3', createdAt: new Date() } : null,
  approveDeviceCode,
  denyDeviceCode,
}))
mock.module('../../middleware/auth.middleware', () => authMockModule())

const app = createTestApp((await import('./device-code.controller')).default)
const watch = { platform: 'wearos', model: 'Pixel Watch 3', deviceId: '3f0e4b8a-8a51-4c1e-9d0a-1f2b3c4d5e6f' }

beforeEach(() => {
  resetAuth()
  poll = { outcome: 'authorization_pending' }
  decision = 'done'
  approveDeviceCode.mockClear()
})

describe('POST /auth/device-codes', () => {
  test('issues codes without a session', async () => {
    setAuthUser(null)
    const res = await req(app).post('/auth/device-codes', { body: watch, headers: { 'x-forwarded-for': '10.9.0.1' } })
    expect(res.status).toBe(201)
    expect(res.body).toMatchObject({ userCode: 'ABCDEF', interval: 5, expiresIn: 600 })
  })

  test('refuses an unknown platform or a device id that is not a uuid', async () => {
    const headers = { 'x-forwarded-for': '10.9.0.2' }
    expect((await req(app).post('/auth/device-codes', { body: { ...watch, platform: 'tizen' }, headers })).status).toBe(422)
    expect((await req(app).post('/auth/device-codes', { body: { ...watch, deviceId: 'abc' }, headers })).status).toBe(422)
  })

  test('allows 10 a minute per IP address', async () => {
    const request = () => req(app).post('/auth/device-codes', { body: watch, headers: { 'x-forwarded-for': '10.9.1.1' } })
    for (let i = 0; i < 10; i++) expect((await request()).status).toBe(201)
    const blocked = await request()
    expect(blocked.status).toBe(429)
    expect(Number(blocked.headers.get('retry-after'))).toBeGreaterThan(0)
    expect((await req(app).post('/auth/device-codes', { body: watch, headers: { 'x-forwarded-for': '10.9.1.2' } })).status).toBe(201)
  })
})

describe('POST /auth/device-codes/token', () => {
  const pollOnce = () => req(app).post('/auth/device-codes/token', { body: { deviceCode: 'pdc_secret' } })

  test.each([
    ['authorization_pending', 428],
    ['slow_down', 429],
    ['expired', 410],
    ['denied', 403],
  ] as const)('answers %s with %i and the code', async (outcome, status) => {
    poll = { outcome }
    const res = await pollOnce()
    expect(res.status).toBe(status)
    expect(res.body.code).toBe(outcome)
  })

  test("hands over the watch's session once approved", async () => {
    poll = { outcome: 'approved', grant }
    const res = await pollOnce()
    expect(res.status).toBe(200)
    expect(res.body).toEqual({ ...grant, expiresAt: grant.expiresAt.toISOString() })
  })
})

describe('approving a code', () => {
  test('describes the watch for a live code and 404s a wrong one', async () => {
    const found = await req(app).get('/auth/device-codes/ABCDEF')
    expect(found.status).toBe(200)
    expect(found.body).toMatchObject({ platform: 'wearos', model: 'Pixel Watch 3' })
    expect((await req(app).get('/auth/device-codes/ZZZZZZ')).status).toBe(404)
  })

  test("approves as a child of the caller's session", async () => {
    const res = await req(app).post('/auth/device-codes/ABCDEF/approve')
    expect(res.status).toBe(204)
    expect(approveDeviceCode).toHaveBeenCalledWith(TEST_USER.id, TEST_SESSION.id, 'ABCDEF')
  })

  test('404s a wrong code and 403s a caller that may not sign a watch in', async () => {
    decision = 'not-found'
    expect((await req(app).post('/auth/device-codes/ZZZZZZ/approve')).status).toBe(404)
    decision = 'not-allowed'
    expect((await req(app).post('/auth/device-codes/ABCDEF/approve')).status).toBe(403)
  })

  test('needs a session to look up, approve or deny', async () => {
    setAuthUser(null)
    expect((await req(app).get('/auth/device-codes/ABCDEF')).status).toBe(401)
    expect((await req(app).post('/auth/device-codes/ABCDEF/approve')).status).toBe(401)
    expect((await req(app).post('/auth/device-codes/ABCDEF/deny')).status).toBe(401)
    expect(approveDeviceCode).not.toHaveBeenCalled()
  })

  test('caps code guesses at 20 a minute per user', async () => {
    setAuthUser({ ...TEST_USER, id: 'guesser' })
    for (let i = 0; i < 20; i++) await req(app).get('/auth/device-codes/ZZZZZZ')
    expect((await req(app).get('/auth/device-codes/ABCDEF')).status).toBe(429)
  })
})
