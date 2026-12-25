import { createHash } from 'node:crypto'
import type { DevicePlatform, PushTokenKind } from '../../types/devices.types'

/** What a push may carry: a type and a random request id, never a name or a place. */
export type PushMessage =
  | { type: 'locate'; requestId: string }
  | { type: 'look'; requestId: string; collapseId: string; alertBody: string }
  | { type: 'shares' }
  | { type: 'sessionRevoked' }

export const LOCATE_TTL_SECONDS = 30

/** The push service that reaches each platform: a watch is woken the way its phone family is. */
export function pushFamily(platform: DevicePlatform): 'ios' | 'android' {
  return platform === 'android' || platform === 'wearos' ? 'android' : 'ios'
}

export function tokenKindFor(platform: DevicePlatform, type: PushMessage['type']): PushTokenKind {
  if (pushFamily(platform) === 'android') return 'fcm'
  return type === 'locate' ? 'apns-location' : 'apns'
}

/** The Apple Watch app is its own APNs topic, under the phone's bundle id. */
export function apnsBundleIdFor(platform: DevicePlatform, bundleId: string): string {
  return platform === 'watchos' ? `${bundleId}.watchkitapp` : bundleId
}

export interface ApnsRequest {
  headers: Record<string, string>
  body: Record<string, unknown>
}

export function buildApnsRequest(
  message: PushMessage,
  bundleId: string,
  now = Date.now(),
): ApnsRequest {
  switch (message.type) {
    case 'locate':
      return {
        headers: {
          'apns-push-type': 'location',
          'apns-topic': `${bundleId}.location-query`,
          'apns-priority': '10',
          'apns-expiration': String(Math.floor(now / 1000) + LOCATE_TTL_SECONDS),
        },
        body: { r: message.requestId },
      }
    case 'look':
      return {
        headers: {
          'apns-push-type': 'alert',
          'apns-topic': bundleId,
          'apns-priority': '10',
          'apns-collapse-id': message.collapseId,
        },
        body: {
          aps: {
            alert: { body: message.alertBody },
            sound: 'default',
            'mutable-content': 1,
            'thread-id': 'looks',
          },
          t: 'look',
          r: message.requestId,
        },
      }
    case 'shares':
      return {
        headers: {
          'apns-push-type': 'background',
          'apns-topic': bundleId,
          'apns-priority': '5',
        },
        body: { aps: { 'content-available': 1 }, t: 'shares' },
      }
    case 'sessionRevoked':
      return {
        headers: {
          'apns-push-type': 'background',
          'apns-topic': bundleId,
          'apns-priority': '5',
        },
        body: { aps: { 'content-available': 1 }, t: 'sessionRevoked' },
      }
  }
}

export function buildFcmMessage(message: PushMessage, token: string) {
  switch (message.type) {
    case 'locate':
      return {
        token,
        android: { priority: 'HIGH', ttl: `${LOCATE_TTL_SECONDS}s`, collapse_key: 'locate' },
        data: { t: 'locate', r: message.requestId },
      }
    case 'look':
      return {
        token,
        android: { priority: 'HIGH' },
        data: { t: 'look', r: message.requestId },
      }
    case 'shares':
      return { token, android: { priority: 'HIGH' }, data: { t: 'shares' } }
    case 'sessionRevoked':
      return { token, android: { priority: 'HIGH' }, data: { t: 'sessionRevoked' } }
  }
}

/** Groups one viewer's looks at one sharer into a single notification. */
export function lookCollapseId(viewerHandle: string, sharerUserId: string): string {
  return createHash('sha256').update(`${viewerHandle}\u0000${sharerUserId}`).digest('hex').slice(0, 32)
}
