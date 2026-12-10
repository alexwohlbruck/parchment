import { t } from 'elysia'
import { DEVICE_FORM_FACTORS, DEVICE_PLATFORMS } from '../../types/devices.types'

export const deviceIdSchema = t.String({
  minLength: 8,
  maxLength: 64,
  pattern: '^[a-zA-Z0-9-]+$',
  description: "The install's `parchment-device-id`",
})

export const deviceSchema = t.Object({
  id: t.String(),
  platform: t.UnionEnum(DEVICE_PLATFORMS),
  formFactor: t.UnionEnum(DEVICE_FORM_FACTORS),
  appVersion: t.Nullable(t.String()),
  osVersion: t.Nullable(t.String()),
  encryptedInfo: t.Nullable(t.String({ description: 'Sealed `{ name, model }`' })),
  encryptedLocation: t.Nullable(t.String({ description: 'Sealed `LocationData`' })),
  locationNonce: t.Nullable(t.String()),
  locationUpdatedAt: t.Nullable(t.String({ format: 'date-time' })),
  isPrimary: t.Boolean({ description: "Whether friends get this device's location" }),
  lastSeenAt: t.Nullable(t.String({ format: 'date-time' })),
  isCurrent: t.Boolean({ description: 'Whether this is the calling session\'s device' }),
})

export const deviceListSchema = t.Object({
  devices: t.Array(deviceSchema),
  primaryDeviceId: t.Nullable(t.String()),
  push: t.Object({ ios: t.Boolean(), android: t.Boolean() }),
})

export const requestAnswerSchema = t.Object({
  status: t.UnionEnum(['fresh', 'requested', 'pending', 'throttled', 'unavailable']),
  requestId: t.Optional(t.String()),
  requestedAt: t.String({ format: 'date-time' }),
  expiresAt: t.String({ format: 'date-time', description: '`requestedAt` + 20 s' }),
  retryAfter: t.Optional(t.Number({ description: 'Seconds, when throttled' })),
})
