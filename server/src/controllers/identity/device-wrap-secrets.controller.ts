import Elysia, { t, status } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import {
  getOrCreateDeviceWrapSecret,
  rotateAllForUser,
} from '../../services/identity/device-wrap-secrets.service'
import { NO_CONTENT } from '../../types/api-response.types'
import { jsonResponse, wrapSecretSchema } from './identity.schemas'

const wrapSecretReadLimit = rateLimitHandler(
  { name: 'device-wrap-secret-read', limit: 60 },
  byUser,
)

const rotateLimit = rateLimitHandler(
  { name: 'device-wrap-secret-rotate', limit: 10 },
  byUser,
)

const app = new Elysia({ prefix: '/users/me' })

app
  .use(requireAuth)
  .get(
    '/devices/:deviceId/wrap-secret',
    async ({ user, params }) => {
      const secret = await getOrCreateDeviceWrapSecret(user.id, params.deviceId)
      return { secret }
    },
    {
      beforeHandle: wrapSecretReadLimit,
      params: t.Object({
        deviceId: t.String({
          minLength: 8,
          maxLength: 64,
          pattern: '^[a-zA-Z0-9-]+$',
        }),
      }),
      detail: {
        tags: ['Users', 'Crypto'],
        summary:
          'Get (or lazily create) the per-device wrap secret used by the ' +
          'client to derive the localStorage-seed wrap key. Idempotent.',
        responses: { 200: jsonResponse(wrapSecretSchema, "This device's wrap secret") },
      },
    },
  )

app
  .use(requireAuth)
  .post(
    '/device-wrap-secrets/rotate',
    async ({ user }) => {
      await rotateAllForUser(user.id)
      return status(204)
    },
    {
      beforeHandle: rotateLimit,
      detail: {
        tags: ['Users', 'Crypto'],
        summary:
          'Rotate every device wrap secret for the current user. Any ' +
          'cached seed envelope on any device becomes un-unwrappable.',
        responses: { 204: NO_CONTENT },
      },
    },
  )

export default app
