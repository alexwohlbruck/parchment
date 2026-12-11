import { describe, test, expect, mock, beforeEach } from 'bun:test'
import type { PushOutcome } from '../../lib/push/push-response'

let apnsOutcomes: PushOutcome[] = []
const apnsCalls: Array<{ token: string; message: unknown }> = []
let tokens: Array<Record<string, unknown>> = []
const deleted: string[] = []

mock.module('../../config/push.config', () => ({
  pushConfig: {
    apns: { keyId: 'k', teamId: 't', privateKey: 'p', bundleId: 'app.parchment.ios' },
    fcm: null,
    relayUrl: null,
  },
}))

mock.module('./apns.client', () => ({
  ApnsClient: class {
    invalidateJwt() {}
    async send(token: string, _env: string, message: unknown) {
      apnsCalls.push({ token, message })
      return { outcome: apnsOutcomes.shift() ?? 'sent', retryAfter: '0' }
    }
  },
}))

mock.module('./push-tokens.service', () => ({
  pushTokensForDevice: async () => tokens,
  deletePushTokenById: async (id: string) => {
    deleted.push(id)
  },
}))

const { sendToDevice, pushAvailability, canLocate } = await import('./push.service')

const iphone = { userId: 'u1', id: 'd1', platform: 'ios' as const }
const pixel = { userId: 'u1', id: 'd2', platform: 'android' as const }

function token(kind: string, capabilities: string[] = ['locate']) {
  return { id: `${kind}-id`, kind, token: `${kind}-token`, environment: 'production', capabilities }
}

beforeEach(() => {
  apnsOutcomes = []
  apnsCalls.length = 0
  deleted.length = 0
  tokens = [token('apns-location'), token('apns', [])]
})

describe('push.service', () => {
  test('reports push only for configured platforms', () => {
    expect(pushAvailability()).toEqual({ ios: true, android: false })
  })

  test('a locate goes to the location token with only the request id', async () => {
    expect(await sendToDevice(iphone, { type: 'locate', requestId: 'r1' })).toBe('sent')
    expect(apnsCalls).toEqual([
      { token: 'apns-location-token', message: { type: 'locate', requestId: 'r1' } },
    ])
  })

  test('a device without the locate capability has no route', async () => {
    tokens = [token('apns-location', [])]
    expect(await sendToDevice(iphone, { type: 'locate', requestId: 'r1' })).toBe('no-route')
    expect(await canLocate(iphone)).toBe(false)
    expect(apnsCalls).toHaveLength(0)
  })

  test('an unconfigured platform has no route', async () => {
    tokens = [token('fcm')]
    expect(await canLocate(pixel)).toBe(false)
    expect(await sendToDevice(pixel, { type: 'locate', requestId: 'r1' })).toBe('no-route')
  })

  test('a dead token is deleted', async () => {
    apnsOutcomes = ['invalid-token']
    expect(await sendToDevice(iphone, { type: 'locate', requestId: 'r1' })).toBe('invalid-token')
    expect(deleted).toEqual(['apns-location-id'])
  })

  test('throttling is retried once, then given up', async () => {
    apnsOutcomes = ['retry', 'retry']
    expect(await sendToDevice(iphone, { type: 'locate', requestId: 'r1' })).toBe('retry')
    expect(apnsCalls).toHaveLength(2)
    expect(deleted).toHaveLength(0)
  })

  test('an expired provider token is reissued and retried once', async () => {
    apnsOutcomes = ['reauth', 'sent']
    expect(await sendToDevice(iphone, { type: 'shares' })).toBe('sent')
    expect(apnsCalls).toHaveLength(2)
  })
})
