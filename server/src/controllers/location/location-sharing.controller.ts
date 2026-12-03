import Elysia, { t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { isFriend } from '../../services/friends/friends.service'
import { isLocalHandle } from '../../services/federation/federation.service'
import { parseHandle } from '../../lib/federation/handle'
import * as locationE2eeService from '../../services/location/location-e2ee.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { isShareActive } from '../../lib/location/location-share'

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

type BroadcastItem = {
  forFriendHandle: string
  encryptedLocation: string
  nonce: string
}

type BroadcastResult =
  | { friendHandle: string; stored: true }
  | {
      friendHandle: string
      stored: false
      reason: 'not-a-friend' | 'not-enabled' | 'expired' | 'replayed' | 'error'
    }

async function storeBroadcastItem(
  userId: string,
  item: BroadcastItem,
): Promise<BroadcastResult> {
  const friendHandle = item.forFriendHandle
  try {
    if (!(await isFriend(userId, friendHandle))) {
      return { friendHandle, stored: false, reason: 'not-a-friend' }
    }
    if (!isLocalHandle(friendHandle)) {
      return { friendHandle, stored: false, reason: 'not-enabled' }
    }

    const config = await locationE2eeService.getLocationSharingConfigForFriend(
      userId,
      friendHandle,
    )
    if (!config?.enabled) {
      return { friendHandle, stored: false, reason: 'not-enabled' }
    }
    if (!isShareActive(config)) {
      return { friendHandle, stored: false, reason: 'expired' }
    }

    const result = await locationE2eeService.storeEncryptedLocation(
      userId,
      friendHandle,
      item.encryptedLocation,
      item.nonce,
    )
    if (!result.stored) {
      return { friendHandle, stored: false, reason: 'replayed' }
    }
    return { friendHandle, stored: true }
  } catch {
    return { friendHandle, stored: false, reason: 'error' }
  }
}

// ============================================================================
// Location Sharing Configuration
// ============================================================================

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
        'it and clears the friend’s marker.',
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

    return { deleted }
  },
  {
    params: t.Object({
      friendHandle: t.String(),
    }),
    detail: {
      tags: ['Location'],
      summary: 'Disable location sharing with a friend',
    },
  },
)

// ============================================================================
// Location Updates (Broadcasting)
// ============================================================================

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
    async ({ body, user, status, t }) => {
      if (!user) {
        return status(401, { message: t('errors.auth.authenticationRequired') })
      }

      const results: BroadcastResult[] = []
      for (let i = 0; i < body.locations.length; i += BROADCAST_CONCURRENCY) {
        const batch = body.locations.slice(i, i + BROADCAST_CONCURRENCY)
        results.push(
          ...(await Promise.all(
            batch.map((item) => storeBroadcastItem(user.id, item)),
          )),
        )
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
          }),
          { maxItems: MAX_BROADCAST_ITEMS },
        ),
      }),
      detail: {
        tags: ['Location'],
        summary: 'Broadcast encrypted location to friends',
        description:
          'Items for a friend whose share has expired are refused with reason ' +
          '`expired`.',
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

export default app
