import Elysia, { t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { acceptedFriendHandles, isFriend } from '../../services/friends/friendships.service'
import { isLocalHandle } from '../../services/federation/federation.service'
import { parseHandle } from '../../lib/federation/handle'
import * as locationE2eeService from '../../services/location/location-e2ee.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { isShareActive } from '../../lib/location/location-share'
import { ON_REQUEST_HOLD_MS } from '../../lib/location/location-request'
import type { LocationSharingConfig } from '../../schema/location.schema'
import {
  BroadcastItem,
  BroadcastResult,
} from '../../types/location-sharing.types'
import { deviceForSession, primaryDevice, touchLastSeen } from '../../services/devices/devices.service'
import * as locationRequestService from '../../services/location/location-request.service'
import {
  LOCATION_RETENTION_MS,
  shareExpirySweep,
  staleLocationSweep,
} from '../../services/location/location-sweep.service'
import {
  getNotifyOnLook,
  setNotifyOnLook,
} from '../../services/location/location-settings.service'
import { buildHandle } from '../../services/federation/federation.service'
import { requestAnswerSchema } from '../devices/devices.schemas'
import { jsonResponse } from '../../types/api-response.types'

const app = new Elysia({ prefix: '/location' }).use(i18nPlugin)

// Rate-limit the broadcast endpoint. Movement-driven gating in the
// client (2s floor, 3m distance threshold, 5min stationary refresh)
// caps a well-behaved client to ~30 req/min while moving. 60/min leaves
// headroom for burst broadcasts (sharing toggle, refresh-and-broadcast)
// without throttling real usage. Anything above is either a bug or abuse.
const updateRateLimit = rateLimitHandler(
  { name: 'location-update', limit: 60, windowMs: 60_000 },
  byUser,
)

const MAX_BROADCAST_ITEMS = 200

const BROADCAST_CONCURRENCY = 8

/** What one broadcast needs to know about the sender, loaded once for every item. */
interface BroadcastContext {
  userId: string
  senderAlias: string | null
  onRequestOnly: boolean
  friends: Set<string>
  configs: Map<string, LocationSharingConfig>
}

async function storeBroadcastItem(
  ctx: BroadcastContext,
  item: BroadcastItem,
): Promise<BroadcastResult> {
  const friendHandle = item.forFriendHandle
  try {
    if (!ctx.friends.has(friendHandle)) {
      return { friendHandle, stored: false, reason: 'not-a-friend' }
    }
    if (!isLocalHandle(friendHandle)) {
      return { friendHandle, stored: false, reason: 'not-enabled' }
    }

    const config = ctx.configs.get(friendHandle)
    if (!config?.enabled) {
      return { friendHandle, stored: false, reason: 'not-enabled' }
    }
    if (!isShareActive(config)) {
      return { friendHandle, stored: false, reason: 'expired' }
    }
    if (
      ctx.onRequestOnly &&
      !locationRequestService.admitsOnRequestAnswer(ctx.userId, friendHandle, item.requestId)
    ) {
      return { friendHandle, stored: false, reason: 'on-request' }
    }

    const result = await locationE2eeService.storeEncryptedLocation(
      ctx.userId,
      friendHandle,
      item.encryptedLocation,
      item.nonce,
      ctx.senderAlias,
    )
    if (!result.stored) {
      return { friendHandle, stored: false, reason: 'replayed' }
    }
    staleLocationSweep.dueBy(Date.now() + LOCATION_RETENTION_MS)
    if (ctx.onRequestOnly) locationRequestService.onRequestHoldSweep.dueBy(Date.now() + ON_REQUEST_HOLD_MS)
    return { friendHandle, stored: true }
  } catch {
    return { friendHandle, stored: false, reason: 'error' }
  }
}

/**
 * Get location sharing config for all friends
 */
app.use(permissions(PermissionId.LOCATION_SHARING)).get(
  '/e2ee/config',
  async ({ user, status, t }) => {
    if (!user) {
      return status(401, { message: t('errors.auth.authenticationRequired') })
    }

    const configs = await locationE2eeService.getLocationSharingConfigs(user.id)
    return { configs }
  },
  {
    detail: {
      tags: ['Location'],
      summary: 'Get location sharing configuration for all friends',
      description:
        'Shares whose `expiresAt` has passed are left out, as though sharing ' +
        'had been turned off.',
    },
  },
)

/**
 * Set location sharing config for a friend
 */
app.use(permissions(PermissionId.LOCATION_SHARING)).post(
  '/e2ee/config',
  async ({ body, user, status, t }) => {
    if (!user) {
      return status(401, { message: t('errors.auth.authenticationRequired') })
    }

    if (!parseHandle(body.friendHandle)) {
      return status(400, { message: t('errors.friends.invalidHandle') })
    }
    if (!(await isFriend(user.id, body.friendHandle))) {
      return status(404, { message: t('errors.notFound.user') })
    }
    if (body.enabled !== false && !isLocalHandle(body.friendHandle)) {
      return status(400, {
        message: t('errors.friends.remoteLocationUnsupported'),
      })
    }

    const expiresAt = body.expiresAt ? new Date(body.expiresAt) : null
    if (expiresAt && !(expiresAt > new Date())) {
      return status(400, { message: t('errors.friends.shareExpiryInPast') })
    }

    const config = await locationE2eeService.setLocationSharingConfig(
      user.id,
      body.friendHandle,
      { enabled: body.enabled, expiresAt },
    )
    if (expiresAt) shareExpirySweep.dueBy(expiresAt)
    void locationRequestService.notifySharesChanged(user.id)

    return { config }
  },
  {
    body: t.Object({
      friendHandle: t.String({ maxLength: 320 }),
      enabled: t.Optional(t.Boolean()),
      expiresAt: t.Optional(
        t.Nullable(
          t.String({
            format: 'date-time',
            description:
              'When sharing ends. Null or omitted shares until turned off.',
          }),
        ),
      ),
    }),
    detail: {
      tags: ['Location'],
      summary: 'Set location sharing configuration for a friend',
      description:
        'The handle must be an accepted friend on this server; sharing with ' +
        'friends on other servers is refused with 400. Turning sharing off ' +
        'also deletes the location held for that friend and clears their marker. ' +
        'An `expiresAt` in the past is refused with 400. Once a share expires ' +
        'the server stops accepting and serving locations for it, then removes ' +
        'it and clears the friend’s marker. Emits `location-share:changed` to the ' +
        'user\'s sessions and wakes the primary device.',
    },
  },
)

/**
 * Disable location sharing with a friend
 */
app.use(permissions(PermissionId.LOCATION_SHARING)).delete(
  '/e2ee/config/:friendHandle',
  async ({ params, user, status, t }) => {
    if (!user) {
      return status(401, { message: t('errors.auth.authenticationRequired') })
    }

    const deleted = await locationE2eeService.disableLocationSharing(
      user.id,
      decodeURIComponent(params.friendHandle),
    )
    void locationRequestService.notifySharesChanged(user.id)

    return { deleted }
  },
  {
    params: t.Object({
      friendHandle: t.String(),
    }),
    detail: {
      tags: ['Location'],
      summary: 'Disable location sharing with a friend',
      description: 'Emits `location-share:changed` to the user\'s sessions.',
    },
  },
)

/**
 * Broadcast encrypted location to friends.
 *
 * Each item is processed independently — one bad item (not a friend,
 * sharing disabled, replay) doesn't fail the whole batch. The response
 * mirrors that with per-item status/reason.
 *
 * Authorization model: a row is stored ONLY when (a) `forFriendHandle`
 * is an accepted friend of the caller AND (b) the caller has explicitly
 * enabled sharing with that friend (`locationSharingConfig.enabled =
 * true`). This is the only authorization gate; without it an
 * authenticated user could fan ciphertext rows out to any handle and
 * use realtime delivery as a presence/fingerprint oracle.
 */
app
  .use(permissions(PermissionId.LOCATION_SHARING))
  .post(
    '/e2ee/update',
    async ({ body, user, session, status, t }) => {
      if (!user) {
        return status(401, { message: t('errors.auth.authenticationRequired') })
      }

      const device = await deviceForSession(session.id)
      const isPrimary = device?.isPrimary === true && device.userId === user.id
      // Clients from before devices existed keep sharing until the user has a primary device.
      if (!isPrimary && (await primaryDevice(user.id))) {
        return {
          results: body.locations.map(
            (item): BroadcastResult => ({
              friendHandle: item.forFriendHandle,
              stored: false,
              reason: 'not-primary',
            }),
          ),
        }
      }
      if (isPrimary) void touchLastSeen(user.id, device!.id)

      const handles = [...new Set(body.locations.map((item) => item.forFriendHandle))]
      const [onRequestOnly, friends, configs] = await Promise.all([
        getNotifyOnLook(user.id),
        acceptedFriendHandles(user.id, handles),
        locationE2eeService.locationSharingConfigsForFriends(user.id, handles),
      ])
      const ctx: BroadcastContext = {
        userId: user.id,
        senderAlias: user.alias ?? null,
        onRequestOnly,
        friends,
        configs,
      }
      const results: BroadcastResult[] = []
      for (let i = 0; i < body.locations.length; i += BROADCAST_CONCURRENCY) {
        const batch = body.locations.slice(i, i + BROADCAST_CONCURRENCY)
        results.push(...(await Promise.all(batch.map((item) => storeBroadcastItem(ctx, item)))))
      }

      return { results }
    },
    {
      beforeHandle: updateRateLimit,
      body: t.Object({
        locations: t.Array(
          t.Object({
            forFriendHandle: t.String({ maxLength: 320 }),
            encryptedLocation: t.String({ maxLength: 16_384 }),
            nonce: t.String({ maxLength: 64 }),
            requestId: t.Optional(
              t.String({
                maxLength: 64,
                description:
                  'The request this item answers. Required while the sender lets friends check on request only.',
              }),
            ),
          }),
          { maxItems: MAX_BROADCAST_ITEMS },
        ),
      }),
      detail: {
        tags: ['Location'],
        summary: 'Broadcast encrypted location to friends',
        description:
          'Once the user has a primary device, only it may send friends its location; every other ' +
          'session\'s items are refused with `not-primary`. A user with no devices yet can share ' +
          'from any session, as clients did before devices existed. Items for a friend whose ' +
          'share has expired are refused with `expired`. While the sender has "Let me ' +
          'know when friends check my location" on, an item is stored only when its ' +
          '`requestId` names an open request from that friend; others are refused with ' +
          '`on-request`, and an answered location is held 5 min after the friend\'s last request.',
      },
    },
  )

/**
 * Get encrypted locations from friends
 */
app.use(permissions(PermissionId.LOCATION_SHARING)).get(
  '/e2ee/friends',
  async ({ user, status, t }) => {
    if (!user) {
      return status(401, { message: t('errors.auth.authenticationRequired') })
    }

    const locations =
      await locationE2eeService.getEncryptedLocationsFromFriends(user.id)

    return {
      locations: locations.map((l) => ({
        id: l.id,
        fromUserId: l.userId,
        senderHandle: l.senderHandle,
        encryptedLocation: l.encryptedLocation,
        nonce: l.nonce,
        updatedAt: l.updatedAt.toISOString(),
      })),
    }
  },
  {
    detail: {
      tags: ['Location'],
      summary: 'Get encrypted locations from friends',
    },
  },
)

const requestViewerLimit = 'Over 60 requests an hour across all friends answers 429 with `Retry-After`.'

app.use(permissions(PermissionId.LOCATION_SHARING)).post(
  '/e2ee/request',
  async ({ body, user, status, t, set }) => {
    if (!user.alias) return status(404, { message: t('errors.notFound.user') })
    const outcome = await locationRequestService.requestFriendLocation(
      { id: user.id, handle: buildHandle(user.alias) },
      body.friendHandle,
      body.reason,
    )
    if (outcome.kind === 'not-found') {
      return status(404, { message: t('errors.notFound.user') })
    }
    if (outcome.kind === 'viewer-limited') {
      set.headers['Retry-After'] = String(outcome.retryAfter)
      return status(429, { message: t('errors.rateLimit.exceeded') })
    }
    return outcome.answer
  },
  {
    body: t.Object({
      friendHandle: t.String({ maxLength: 320 }),
      reason: t.UnionEnum(['open', 'live'], {
        description: '`open` when the friend\'s page opens or is refreshed; `live` for its 45 s repeats',
      }),
    }),
    detail: {
      tags: ['Location'],
      summary: "Ask a friend's primary device for a fresh location",
      description:
        'Statuses: `fresh` (the location held for you is under 60 s old; nothing sent), ' +
        '`requested` (a push went to the friend\'s primary), `pending` (a request is already ' +
        'in flight; you join it), `throttled` (over the friend\'s limit of 30 pushes an hour ' +
        'or 120 a day; see `retryAfter`), `unavailable` (no primary, or it can\'t be woken). ' +
        'One push per viewer per friend every 30 s; viewers within 20 s share one push. ' +
        requestViewerLimit +
        ' Anything but an accepted friend on this server with an active share for you is 404, ' +
        'so the endpoint can\'t be used to probe. The push carries only a request id. ' +
        'Requests are held in memory only and never logged with handles.',
      responses: {
        200: jsonResponse(requestAnswerSchema, 'What happened to the request'),
        404: { description: 'Not a friend sharing with you' },
        429: { description: 'Over the per-viewer limit' },
      },
    },
  },
)

app.use(permissions(PermissionId.LOCATION_SHARING)).get(
  '/e2ee/requests/:requestId',
  async ({ params, user, session, status, t }) => {
    const resolved = await locationRequestService.resolveRequest(
      params.requestId,
      user.id,
      session.id,
    )
    if (!resolved) return status(404, { message: t('errors.notFound.resource') })
    return resolved
  },
  {
    params: t.Object({ requestId: t.String({ maxLength: 64 }) }),
    detail: {
      tags: ['Location'],
      summary: 'Resolve a request id from a push',
      description:
        'Answers only the device the request was sent to (or, for a look notification, ' +
        'any of the sharer\'s devices), for about a minute after it was made.',
      responses: {
        200: jsonResponse(
          t.Object({
            kind: t.UnionEnum(['friend', 'device']),
            viewers: t.Array(t.String(), { description: 'Handles that asked; send them the fix' }),
            look: t.Boolean({ description: 'Whether this request notified the sharer' }),
          }),
          'What the request asks of this device',
        ),
        404: { description: 'Expired, or meant for another device' },
      },
    },
  },
)

const settingsSchema = t.Object({
  notifyOnLook: t.Boolean({
    description:
      'Let me know when friends check my location. On: nothing is held for friends, ' +
      'each look is an explicit, notified request.',
  }),
})

app.use(permissions(PermissionId.LOCATION_SHARING)).get(
  '/e2ee/settings',
  async ({ user }) => ({ notifyOnLook: await getNotifyOnLook(user.id) }),
  {
    detail: {
      tags: ['Location'],
      summary: 'Get location sharing settings',
      responses: { 200: jsonResponse(settingsSchema, 'The settings') },
    },
  },
)

app.use(permissions(PermissionId.LOCATION_SHARING)).put(
  '/e2ee/settings',
  async ({ user, body }) => {
    const changed = await setNotifyOnLook(user.id, body.notifyOnLook)
    if (changed && !body.notifyOnLook) void locationRequestService.refreshPrimary(user.id)
    return { notifyOnLook: body.notifyOnLook }
  },
  {
    body: settingsSchema,
    detail: {
      tags: ['Location'],
      summary: 'Update location sharing settings',
      description:
        'Turning `notifyOnLook` on deletes every location held for friends and clears their ' +
        'markers; friends see `locationOnRequest` and must open your page to check. Turning ' +
        'it off asks the primary for a fix. Emits `location-settings:changed` to friends with ' +
        'an active share and to your own sessions.',
      responses: { 200: jsonResponse(settingsSchema, 'The saved settings') },
    },
  },
)

export default app
