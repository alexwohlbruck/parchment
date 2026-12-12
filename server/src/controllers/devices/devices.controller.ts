import Elysia, { t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import * as devicesService from '../../services/devices/devices.service'
import {
  locateDevice,
  refreshPrimary,
} from '../../services/location/location-request.service'
import { pushAvailability } from '../../services/push/push.service'
import { deletePushToken, savePushToken } from '../../services/push/push-tokens.service'
import { NO_CONTENT, jsonResponse } from '../../types/api-response.types'
import {
  DEVICE_FORM_FACTORS,
  DEVICE_PLATFORMS,
  PUSH_ENVIRONMENTS,
  PUSH_TOKEN_KINDS,
} from '../../types/devices.types'
import {
  deviceIdSchema,
  deviceListSchema,
  deviceSchema,
  requestAnswerSchema,
} from './devices.schemas'

const app = new Elysia({ prefix: '/devices' }).use(i18nPlugin)

const bySession = (ctx: unknown) => (ctx as { session?: { id?: string } }).session?.id

const registerRateLimit = rateLimitHandler({ name: 'device-register', limit: 30 }, byUser)
const reportRateLimit = rateLimitHandler({ name: 'device-location', limit: 30 }, bySession)
const tokenRateLimit = rateLimitHandler({ name: 'device-push-token', limit: 30 }, byUser)

const NOT_A_DEVICE =
  'Only a session signed in on the iOS or Android app is a device; API keys and the web are refused.'

/**
 * Every route here acts for a signed-in app install. API keys can't be
 * devices: their id is not a session, and a device row is bound to one.
 */
const sessions = new Elysia()
  .use(requireAuth)
  .onBeforeHandle(({ scopes, status, t }) => {
    if (scopes) return status(403, { message: t('errors.auth.tokenNotAllowed') })
  })

sessions.post(
  '/',
  async ({ user, session, body }) => {
    const { row } = await devicesService.registerDevice(user.id, session.id, body)
    const primary = row.isPrimary ? row : await devicesService.primaryDevice(user.id)
    return {
      device: devicesService.toDevice(row, session.id),
      primaryDeviceId: primary?.id ?? null,
    }
  },
  {
    beforeHandle: registerRateLimit,
    body: t.Object({
      deviceId: deviceIdSchema,
      platform: t.UnionEnum(DEVICE_PLATFORMS),
      formFactor: t.UnionEnum(DEVICE_FORM_FACTORS),
      appVersion: t.Optional(t.Nullable(t.String({ maxLength: 64 }))),
      osVersion: t.Optional(t.Nullable(t.String({ maxLength: 64 }))),
      encryptedInfo: t.Optional(
        t.Nullable(
          t.String({
            maxLength: 4_096,
            description: 'v2 envelope of `{ name, model }` under the device key; omitted until the identity is ready.',
          }),
        ),
      ),
    }),
    detail: {
      tags: ['Devices'],
      summary: 'Register this app install, or refresh it on launch',
      description:
        'Binds the calling session to the device. A watch (`platform` `watchos` or `wearos`, `formFactor` ' +
        '`watch`) registers only to hold push tokens: it never becomes primary, and it is sent a silent ' +
        '`sessionRevoked` push when its session ends. A device id last seen under another ' +
        'session of the same user signs that session out: one device, one session. ' +
        'Only a newly created device claims primary, and only when the user has none; ' +
        'an existing device never takes over by itself. ' +
        NOT_A_DEVICE,
      responses: {
        200: jsonResponse(
          t.Object({ device: deviceSchema, primaryDeviceId: t.Nullable(t.String()) }),
          'The device and the current primary',
        ),
      },
    },
  },
)

sessions.get(
  '/',
  async ({ user, session }) => {
    const rows = await devicesService.listDevices(user.id)
    return {
      devices: rows.map((row) => devicesService.toDevice(row, session.id)),
      primaryDeviceId: rows.find((row) => row.isPrimary)?.id ?? null,
      push: pushAvailability(),
    }
  },
  {
    detail: {
      tags: ['Devices'],
      summary: "List the user's devices",
      description:
        'Names, models and locations are ciphertext only the user can open. ' +
        '`push` says which platforms this server can wake for on-demand locations.',
      responses: { 200: jsonResponse(deviceListSchema, 'Devices, the primary and push availability') },
    },
  },
)

sessions.post(
  '/current/primary',
  async ({ user, session, status, t }) => {
    const device = await devicesService.makePrimary(user.id, session.id)
    if (!device) return status(404, { message: t('errors.notFound.device') })
    if (device === 'watch') return status(409, { message: t('errors.devices.watchNotAllowed') })
    void refreshPrimary(user.id)
    return { device: devicesService.toDevice(device, session.id) }
  },
  {
    detail: {
      tags: ['Devices'],
      summary: "Use this device as the user's location",
      description:
        'Makes the calling session\'s device the only primary. Locations held for friends ' +
        'are dropped without clearing their markers, and the new primary is asked for a ' +
        'fix when a share is on. Offered only from the device itself. A watch can never be primary. ' +
        NOT_A_DEVICE,
      responses: {
        200: jsonResponse(t.Object({ device: deviceSchema }), 'The new primary'),
        404: { description: 'This session is not a registered device' },
        409: { description: 'This device is a watch, which never shares its location' },
      },
    },
  },
)

sessions.delete(
  '/current',
  async ({ user, session, set }) => {
    await devicesService.removeCurrentDevice(user.id, session.id)
    set.status = 204
  },
  {
    detail: {
      tags: ['Devices'],
      summary: 'Forget this device before signing out',
      description: 'Deletes the device and its push tokens. The session itself ends with sign-out.',
      responses: { 204: NO_CONTENT },
    },
  },
)

sessions.delete(
  '/:id',
  async ({ user, params, status, t, set }) => {
    if (!(await devicesService.removeDevice(user.id, params.id))) {
      return status(404, { message: t('errors.notFound.device') })
    }
    set.status = 204
  },
  {
    params: t.Object({ id: deviceIdSchema }),
    detail: {
      tags: ['Devices'],
      summary: 'Remove a device and sign it out',
      description: 'Revokes the device\'s session; its row and push tokens go with it.',
      responses: { 204: NO_CONTENT, 404: { description: 'No such device for this user' } },
    },
  },
)

sessions.post(
  '/current/location',
  async ({ user, session, body, status, t, set }) => {
    const result = await devicesService.reportLocation(
      user.id,
      session.id,
      body.encryptedLocation,
      body.nonce,
    )
    if (result === 'no-device') return status(404, { message: t('errors.notFound.device') })
    if (result === 'watch') return status(409, { message: t('errors.devices.watchNotAllowed') })
    if (result === 'replayed') return status(409, { message: t('errors.location.replayed') })
    set.status = 204
  },
  {
    beforeHandle: reportRateLimit,
    body: t.Object({
      encryptedLocation: t.String({
        maxLength: 16_384,
        description: 'v2 envelope of `LocationData` under the device key, bound to `nonce`',
      }),
      nonce: t.String({
        maxLength: 64,
        description: "The sender's `sentAt`, ISO 8601 with milliseconds and `Z`",
      }),
    }),
    detail: {
      tags: ['Devices'],
      summary: "Report this device's location to its owner",
      description:
        'Keeps only the latest report. The nonce must be strictly newer than the stored one. ' +
        'Limited to 30 a minute per session. A watch never reports its location.',
      responses: {
        204: NO_CONTENT,
        404: { description: 'This session is not a registered device' },
        409: { description: 'The nonce is not newer than the stored report, or this device is a watch' },
      },
    },
  },
)

sessions.post(
  '/:id/locate',
  async ({ user, params, status, t }) => {
    const answer = await locateDevice(user.id, params.id)
    if (!answer) return status(404, { message: t('errors.notFound.device') })
    return answer
  },
  {
    params: t.Object({ id: deviceIdSchema }),
    detail: {
      tags: ['Devices'],
      summary: 'Ask one of your devices for a fresh location',
      description:
        'Wakes the device by push and over realtime; it answers with a report. ' +
        '`throttled` past 1 a minute per device or 20 an hour per user; `unavailable` ' +
        'when the device has no push route and no open connection. The push carries only a request id.',
      responses: {
        200: jsonResponse(requestAnswerSchema, 'What happened to the request'),
        404: { description: 'No such device for this user' },
      },
    },
  },
)

sessions.put(
  '/current/push-tokens',
  async ({ user, session, body, headers, status, t, set }) => {
    const device = await devicesService.deviceForSession(session.id)
    if (!device) return status(404, { message: t('errors.notFound.device') })
    await savePushToken(user.id, device.id, {
      ...body,
      locale: headers['accept-language'] ?? null,
    })
    set.status = 204
  },
  {
    beforeHandle: tokenRateLimit,
    body: t.Object({
      kind: t.UnionEnum(PUSH_TOKEN_KINDS),
      token: t.String({ minLength: 1, maxLength: 4_096 }),
      environment: t.Optional(t.Nullable(t.UnionEnum(PUSH_ENVIRONMENTS))),
      capabilities: t.Array(t.Literal('locate'), {
        maxItems: 8,
        description: '`locate` when a push will get a fix right now',
      }),
    }),
    detail: {
      tags: ['Devices'],
      summary: "Store this device's push token",
      description:
        '`apns-location` and `apns` on iOS, `apns` on watchOS, `fcm` on Android and Wear OS. Re-sent on every launch and ' +
        'whenever a permission changes; tokens not refreshed in 60 days are deleted. A token ' +
        'seen on another device moves here. `Accept-Language` picks the language of alert fallbacks.',
      responses: { 204: NO_CONTENT, 404: { description: 'This session is not a registered device' } },
    },
  },
)

sessions.delete(
  '/current/push-tokens/:kind',
  async ({ user, session, params, status, t, set }) => {
    const device = await devicesService.deviceForSession(session.id)
    if (!device) return status(404, { message: t('errors.notFound.device') })
    await deletePushToken(user.id, device.id, params.kind)
    set.status = 204
  },
  {
    params: t.Object({ kind: t.UnionEnum(PUSH_TOKEN_KINDS) }),
    detail: {
      tags: ['Devices'],
      summary: "Delete one of this device's push tokens",
      responses: { 204: NO_CONTENT, 404: { description: 'This session is not a registered device' } },
    },
  },
)

app.use(sessions)

export default app
