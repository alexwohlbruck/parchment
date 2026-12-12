import { describe, test, expect } from 'bun:test'
import {
  apnsBundleIdFor,
  buildApnsRequest,
  buildFcmMessage,
  lookCollapseId,
  tokenKindFor,
  type PushMessage,
} from './push-payload'
import { classifyApnsResponse, classifyFcmResponse, retryDelayMs } from './push-response'

const REQUEST_ID = '6f1c2d4e-0000-4000-8000-000000000001'
const messages: PushMessage[] = [
  { type: 'locate', requestId: REQUEST_ID },
  {
    type: 'look',
    requestId: REQUEST_ID,
    collapseId: lookCollapseId('alice@parchment.app', 'user-1'),
    alertBody: 'A friend checked your location',
  },
  { type: 'shares' },
  { type: 'sessionRevoked' },
]

describe('push payloads', () => {
  test('carry nothing but a type and the request id', () => {
    for (const message of messages) {
      const apns = JSON.stringify(buildApnsRequest(message, 'app.parchment.ios', 0))
      const fcm = JSON.stringify(buildFcmMessage(message, 'tok'))
      for (const text of [apns, fcm]) {
        expect(text).not.toContain('alice')
        expect(text).not.toContain('user-1')
        expect(text).not.toMatch(/lat|lng|latitude|longitude|name/i)
      }
    }
  })

  test('a locate goes to the location-query topic and expires in 30 s', () => {
    const { headers, body } = buildApnsRequest(messages[0], 'app.parchment.ios', 1_000_000)
    expect(headers['apns-push-type']).toBe('location')
    expect(headers['apns-topic']).toBe('app.parchment.ios.location-query')
    expect(headers['apns-priority']).toBe('10')
    expect(headers['apns-expiration']).toBe(String(1_000 + 30))
    expect(body).toEqual({ r: REQUEST_ID })
  })

  test('a look is a mutable alert grouped as looks, collapsed per viewer', () => {
    const { headers, body } = buildApnsRequest(messages[1], 'app.parchment.ios')
    expect(headers['apns-push-type']).toBe('alert')
    expect(headers['apns-collapse-id']).toHaveLength(32)
    expect((body.aps as Record<string, unknown>)['thread-id']).toBe('looks')
    expect((body.aps as Record<string, unknown>)['mutable-content']).toBe(1)
  })

  test('a share change is a low-priority background push', () => {
    const { headers } = buildApnsRequest(messages[2], 'app.parchment.ios')
    expect(headers['apns-push-type']).toBe('background')
    expect(headers['apns-priority']).toBe('5')
  })

  test('a revoked session wakes a watch silently, carrying only its type', () => {
    const { headers, body } = buildApnsRequest(messages[3], 'app.parchment.ios')
    expect(headers['apns-push-type']).toBe('background')
    expect(body).toEqual({ aps: { 'content-available': 1 }, t: 'sessionRevoked' })
    expect(buildFcmMessage(messages[3], 'tok')).toEqual({
      token: 'tok',
      android: { priority: 'HIGH' },
      data: { t: 'sessionRevoked' },
    })
  })

  test('watches use their family\'s service, the Apple Watch under its own topic', () => {
    expect(tokenKindFor('wearos', 'sessionRevoked')).toBe('fcm')
    expect(tokenKindFor('watchos', 'sessionRevoked')).toBe('apns')
    expect(apnsBundleIdFor('watchos', 'app.parchment.ios')).toBe('app.parchment.ios.watchkitapp')
    expect(apnsBundleIdFor('ios', 'app.parchment.ios')).toBe('app.parchment.ios')
  })

  test('FCM locates are high priority with a 30 s ttl', () => {
    expect(buildFcmMessage(messages[0], 'tok')).toEqual({
      token: 'tok',
      android: { priority: 'HIGH', ttl: '30s', collapse_key: 'locate' },
      data: { t: 'locate', r: REQUEST_ID },
    })
  })

  test('the token kind follows the platform and message', () => {
    expect(tokenKindFor('ios', 'locate')).toBe('apns-location')
    expect(tokenKindFor('ios', 'look')).toBe('apns')
    expect(tokenKindFor('android', 'locate')).toBe('fcm')
  })

  test('collapse ids differ per viewer and are stable', () => {
    expect(lookCollapseId('a@x', 'u')).toBe(lookCollapseId('a@x', 'u'))
    expect(lookCollapseId('a@x', 'u')).not.toBe(lookCollapseId('b@x', 'u'))
  })
})

describe('push responses', () => {
  test('APNs dead tokens are deleted', () => {
    expect(classifyApnsResponse(410, 'Unregistered')).toBe('invalid-token')
    expect(classifyApnsResponse(400, 'BadDeviceToken')).toBe('invalid-token')
    expect(classifyApnsResponse(400, 'DeviceTokenNotForTopic')).toBe('invalid-token')
    expect(classifyApnsResponse(400, 'BadTopic')).toBe('failed')
  })

  test('APNs throttling retries and an expired JWT reauthenticates', () => {
    expect(classifyApnsResponse(429)).toBe('retry')
    expect(classifyApnsResponse(503)).toBe('retry')
    expect(classifyApnsResponse(403, 'ExpiredProviderToken')).toBe('reauth')
    expect(classifyApnsResponse(200)).toBe('sent')
  })

  test('FCM unregistered and bad token arguments are deleted', () => {
    expect(classifyFcmResponse(404, { error: { details: [{ errorCode: 'UNREGISTERED' }] } })).toBe(
      'invalid-token',
    )
    expect(
      classifyFcmResponse(400, {
        error: { status: 'INVALID_ARGUMENT', details: [{ fieldViolations: [{ field: 'message.token' }] }] },
      }),
    ).toBe('invalid-token')
    expect(classifyFcmResponse(400, { error: { status: 'INVALID_ARGUMENT' } })).toBe('failed')
    expect(classifyFcmResponse(503, null)).toBe('retry')
  })

  test('retry waits honour Retry-After within 5 s', () => {
    expect(retryDelayMs(null)).toBe(1_000)
    expect(retryDelayMs('2')).toBe(2_000)
    expect(retryDelayMs('120')).toBe(5_000)
  })
})
