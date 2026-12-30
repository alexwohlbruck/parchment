import type { Serialized } from './wire.types'

export const DEVICE_PLATFORMS = ['ios', 'android', 'watchos', 'wearos'] as const
export type DevicePlatform = (typeof DEVICE_PLATFORMS)[number]

export const DEVICE_FORM_FACTORS = ['phone', 'tablet', 'watch'] as const
export type DeviceFormFactor = (typeof DEVICE_FORM_FACTORS)[number]

export const PUSH_TOKEN_KINDS = ['apns-location', 'apns', 'fcm'] as const
export type PushTokenKind = (typeof PUSH_TOKEN_KINDS)[number]

export const PUSH_CAPABILITIES = ['locate'] as const
export type PushCapability = (typeof PUSH_CAPABILITIES)[number]

export const PUSH_ENVIRONMENTS = ['sandbox', 'production'] as const
export type PushEnvironment = (typeof PUSH_ENVIRONMENTS)[number]

export interface Device {
  id: string
  platform: DevicePlatform
  formFactor: DeviceFormFactor
  appVersion: string | null
  osVersion: string | null
  /** v2 envelope of `{ name, model }`, sealed under the user's device key. */
  encryptedInfo: string | null
  /** v2 envelope of `LocationData`, bound to `locationNonce`. */
  encryptedLocation: string | null
  locationNonce: string | null
  locationUpdatedAt: Date | null
  isPrimary: boolean
  lastSeenAt: Date | null
  isCurrent: boolean
}

export type DeviceWire = Serialized<Device>

/** Which platforms this server can wake by push. */
export interface PushAvailability {
  ios: boolean
  android: boolean
}

export interface DeviceList {
  devices: Device[]
  primaryDeviceId: string | null
  push: PushAvailability
}

export type RequestStatus =
  | 'fresh'
  | 'requested'
  | 'pending'
  | 'throttled'
  | 'unavailable'

export type RequestReason = 'open' | 'live'

export interface RequestAnswer {
  status: RequestStatus
  requestId?: string
  requestedAt: Date
  expiresAt: Date
  retryAfter?: number
}

export interface ResolvedRequest {
  kind: 'friend' | 'device'
  viewers: string[]
  look: boolean
}
