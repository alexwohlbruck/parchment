import Elysia, { t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { byIp, byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import {
  approveDeviceCode,
  denyDeviceCode,
  describeDeviceCode,
  pollDeviceCode,
  requestDeviceCode,
} from '../../services/auth/device-code.service'
import { COMPANION_PLATFORMS } from '../../lib/auth/companion-device'
import { DEVICE_CODE_POLL_SECONDS, DEVICE_CODE_TTL_SECONDS } from '../../lib/auth/device-code'
import { ErrorResponseSchema } from '../../types/api-response.types'
import { companionDeviceFields, companionGrantSchema } from './auth.schemas'

const requestLimit = rateLimitHandler({ name: 'device-code-request', limit: 10 }, byIp)
// Shared by lookup, approve and deny, so guessing codes is capped per user.
const entryLimit = rateLimitHandler({ name: 'device-code-entry', limit: 20 }, byUser)

const userCodeParams = t.Object({
  userCode: t.String({ maxLength: 16, description: 'The 6-character code the watch shows; spaces, dashes and case are ignored.' }),
})

const POLL_ERRORS = {
  authorization_pending: { status: 428, message: 'errors.auth.deviceCodePending' },
  slow_down: { status: 429, message: 'errors.auth.deviceCodeSlowDown' },
  expired: { status: 410, message: 'errors.auth.deviceCodeExpired' },
  denied: { status: 403, message: 'errors.auth.deviceCodeDenied' },
} as const

const app = new Elysia({ prefix: '/auth/device-codes' })
  .use(i18nPlugin)

  .post('/', ({ body, status }) => requestDeviceCode(body).then((issue) => status(201, issue)), {
    beforeHandle: requestLimit,
    body: t.Object(companionDeviceFields),
    response: {
      201: t.Object({
        deviceCode: t.String({ description: 'Secret the watch polls `POST /auth/device-codes/token` with. Never shown.' }),
        userCode: t.String({ description: 'Shown on the watch in two groups of three, for the user to enter at `verificationUri`.' }),
        verificationUri: t.String({ description: 'Where the user enters the code: `https://map.parchment.app/link` on the hosted service.' }),
        interval: t.Number({ description: 'Seconds to wait between polls.' }),
        expiresIn: t.Number({ description: 'Seconds until both codes expire.' }),
      }),
      429: ErrorResponseSchema,
    },
    detail: {
      tags: ['Auth'],
      summary: 'Start signing a watch in with a code',
      description:
        `RFC 8628 device authorization for a watch with no phone to sign it in. Needs no session. Both codes expire after ${DEVICE_CODE_TTL_SECONDS / 60} minutes. ` +
        'The user code is 6 characters from an alphabet without `0`, `O`, `1`, `I` or `L`. ' +
        'Limited to 10 a minute per IP address; past that it returns 429 with `Retry-After`.',
    },
  })

  .post(
    '/token',
    async ({ body, status, t }) => {
      const poll = await pollDeviceCode(body.deviceCode)
      if (poll.outcome === 'approved') return poll.grant
      const error = POLL_ERRORS[poll.outcome]
      return status(error.status, { message: t(error.message), code: poll.outcome })
    },
    {
      body: t.Object({ deviceCode: t.String({ maxLength: 128 }) }),
      response: {
        200: companionGrantSchema,
        403: ErrorResponseSchema,
        410: ErrorResponseSchema,
        428: ErrorResponseSchema,
        429: ErrorResponseSchema,
      },
      detail: {
        tags: ['Auth'],
        summary: 'Poll for a watch session',
        description:
          `Poll every ${DEVICE_CODE_POLL_SECONDS} seconds (the \`interval\` from \`POST /auth/device-codes\`) until the code is approved, denied or expired. ` +
          'Needs no session. Each error carries `code`:\n\n' +
          '- `428 authorization_pending`: nobody has entered the code yet; poll again after the interval.\n' +
          '- `429 slow_down`: polled sooner than the interval. Clients must back off: add 5 seconds to their interval for the rest of this code.\n' +
          '- `410 expired`: the code expired, or its session was already collected. Start again with a new code.\n' +
          '- `403 denied`: the user declined.\n\n' +
          "Once approved, answers 200 with the watch's session exactly once. " +
          "The session is a child of the approver's: ending that session ends the watch's too.",
      },
    },
  )

  .group('', (app) =>
    app
      .use(requireAuth)
      .get(
        '/:userCode',
        async ({ params, status, t }) =>
          (await describeDeviceCode(params.userCode)) ??
          status(404, { message: t('errors.auth.deviceCodeNotFound') }),
        {
          beforeHandle: entryLimit,
          params: userCodeParams,
          response: {
            200: t.Object({
              platform: t.UnionEnum(COMPANION_PLATFORMS),
              model: t.String(),
              createdAt: t.Date(),
            }),
            404: ErrorResponseSchema,
            429: ErrorResponseSchema,
          },
          detail: {
            tags: ['Auth'],
            summary: 'Look up a watch sign-in code',
            description:
              'What is asking to sign in with this code, for the approval page to show. ' +
              '404 when the code is wrong, expired, or already approved or denied. ' +
              'Lookups, approvals and denials share a limit of 20 a minute per user.',
          },
        },
      )
      .post(
        '/:userCode/approve',
        async ({ user, session, params, set, status, t }) => {
          const result = await approveDeviceCode(user.id, session.id, params.userCode)
          if (result === 'not-found') return status(404, { message: t('errors.auth.deviceCodeNotFound') })
          if (result === 'not-allowed') return status(403, { message: t('errors.auth.companionNotAllowed') })
          set.status = 204
        },
        {
          beforeHandle: entryLimit,
          params: userCodeParams,
          response: { 204: t.Void(), 403: ErrorResponseSchema, 404: ErrorResponseSchema, 429: ErrorResponseSchema },
          detail: {
            tags: ['Auth'],
            summary: 'Approve a watch sign-in code',
            description:
              "Signs the watch in as a child of the caller's session: ending that session ends the watch's too. " +
              'The watch collects its session on its next poll. ' +
              '403 when the caller is itself a watch session or a token; 404 when the code is wrong, expired, or already used.',
          },
        },
      )
      .post(
        '/:userCode/deny',
        async ({ params, set, status, t }) => {
          if ((await denyDeviceCode(params.userCode)) === 'not-found') {
            return status(404, { message: t('errors.auth.deviceCodeNotFound') })
          }
          set.status = 204
        },
        {
          beforeHandle: entryLimit,
          params: userCodeParams,
          response: { 204: t.Void(), 404: ErrorResponseSchema, 429: ErrorResponseSchema },
          detail: {
            tags: ['Auth'],
            summary: 'Decline a watch sign-in code',
            description: 'The watch is told `denied` on its next poll. 404 when the code is wrong, expired, or already used.',
          },
        },
      ),
  )

export default app
