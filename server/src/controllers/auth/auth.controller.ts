import Elysia, { t } from 'elysia'
import {
  getSession,
  requireAuth,
  getSessionId,
} from '../../middleware/auth.middleware'
import {
  generateWebauthnOptions,
  generatePrfAssertionOptions,
  generatePrfEnrollOptionsForCredential,
} from '../../services/auth/webauthn-options.service'
import {
  createSession,
  destroySession,
  destroyAllSessions,
  destroyOtherSessions,
} from '../../services/auth/session.service'
import {
  deletePasskey,
  listPasskeys,
  recordPasskeySignIn,
  registerPasskey,
  verifyPasskeyAssertion,
} from '../../services/auth/passkey.service'
import {
  redeemSignInCode,
  requestSignInCode,
} from '../../services/auth/sign-in-code.service'
import {
  listSessionSummaries,
  revokeSession,
  setSessionKeyScope,
} from '../../services/auth/user-sessions.service'
import { SESSION_KEY_SCOPES } from '../../types/auth.types'
import {
  getCurrentAccount,
  getSessionAccess,
} from '../../services/auth/current-account.service'
import { fetchUser } from '../../services/user/user.service'
import type {
  AuthenticationResponseJSON,
  RegistrationResponseJSON,
} from '@simplewebauthn/types'
import {
  byEmail,
  byIp,
  byUser,
  rateLimitHandler,
} from '../../middleware/rate-limit.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { NO_CONTENT, jsonObject } from '../../types/api-response.types'
import { createCompanionSession } from '../../services/auth/companion-session.service'
import { COMPANION_PLATFORMS } from '../../lib/auth/companion-device'
import {
  companionDeviceFields,
  companionGrantSchema,
  jsonResponse,
  sessionAccessSchema,
  webauthnCreationOptionsSchema,
  webauthnPrfRequestOptionsSchema,
} from './auth.schemas'

const passkeySummarySchema = t.Object({
  id: t.String(),
  name: t.String(),
  deviceType: t.String(),
  backedUp: t.Boolean(),
  createdAt: t.Date(),
})

// Rate limits on the PRF-options endpoints. These hand out WebAuthn
// challenges that an attacker with a valid session cookie could
// otherwise burn in a loop (either to waste authenticator state or as
// part of a side-channel probe). Keep both well under the expected
// per-user ceiling of "one tap every few seconds."
const prfAssertRateLimit = rateLimitHandler(
  { name: 'prf-assert-options', limit: 30 },
  byUser,
)
const prfEnrollRateLimit = rateLimitHandler(
  { name: 'prf-enroll-options', limit: 30 },
  byUser,
)

const FIFTEEN_MINUTES = 15 * 60_000
const ONE_HOUR = 60 * 60_000

const companionLimit = rateLimitHandler(
  { name: 'companion-session', limit: 10, windowMs: ONE_HOUR },
  byUser,
)

const sessionUserSchema = t.Object({
  id: t.String(),
  email: t.String(),
  firstName: t.Nullable(t.String()),
  lastName: t.Nullable(t.String()),
  alias: t.Nullable(t.String()),
  picture: t.Nullable(t.String()),
  onboardingCompletedAt: t.Nullable(t.Date()),
})

const signedInSchema = t.Object({ token: t.String(), user: sessionUserSchema })
const messageSchema = t.Object({ message: t.String() })

const signInIpLimit = rateLimitHandler({ name: 'sign-in-ip', limit: 30 }, byIp)
const codeRequestLimit = rateLimitHandler(
  { name: 'otp-request', limit: 5, windowMs: FIFTEEN_MINUTES },
  byEmail,
)
// The code is 8 digits; this caps guessing at a handful per code lifetime.
const codeAttemptLimit = rateLimitHandler(
  { name: 'otp-attempt', limit: 10, windowMs: FIFTEEN_MINUTES },
  byEmail,
)

const app = new Elysia({ prefix: '/auth' }).use(i18nPlugin)

/** Matches the session cookie's attributes; a challenge only lives for one ceremony. */
const challengeCookie = {
  httpOnly: true,
  secure: process.env.NODE_ENV === 'production',
  sameSite: 'lax',
  path: '/',
  maxAge: 5 * 60,
} as const

app.post(
  '/verify',
  async ({ body: { email }, set, status, t, language }) => {
    const result = await requestSignInCode(email, language)
    if (result === 'user-not-found') {
      return status(404, { message: t('errors.notFound.user') })
    }
    set.status = result === 'sent' ? 201 : 500
  },
  {
    beforeHandle: [signInIpLimit, codeRequestLimit],
    detail: {
      tags: ['Auth'],
      description:
        'Verify an email address by requesting a one-time password. The code is valid for 15 minutes and is single-use. Limited to 5 codes per address every 15 minutes and 30 sign-in requests per IP address a minute; past that it returns 429 with `Retry-After`.',
      responses: { 201: { description: 'The code was emailed; no body' } },
    },
    body: t.Object({
      email: t.String({
        format: 'email',
      }),
    }),
  },
)

app.group('/passkeys', (app) => {
  app.group('/register', (app) => {
    app.use(requireAuth).post(
      '/options',
      async ({ user, cookie: { challenge }, set }) => {
        const { email } = await fetchUser(user.id)

        try {
          const options = await generateWebauthnOptions(
            'register',
            user.id,
            email,
          )
          challenge.set({ value: options.challenge, ...challengeCookie })
          return options
        } catch (err) {
          set.status = 500
        }
      },
      {
        detail: {
          tags: ['Auth'],
          summary: 'Get passkey registration options',
          responses: { 200: jsonResponse(webauthnCreationOptionsSchema, 'Registration options; the challenge is also set as a cookie') },
        },
      },
    )

    app.use(requireAuth).post(
      '/verify',
      async ({ body, set, user, cookie: { challenge }, status, t, request }) => {
        if (!user) return (set.status = 401)
        if (!challenge.value) return (set.status = 400)

        const passkey = await registerPasskey({
          userId: user.id,
          response: body as RegistrationResponseJSON & { name?: string },
          expectedChallenge: (challenge.value as string) ?? '',
          userAgent: request.headers.get('user-agent') ?? undefined,
        })

        if (!passkey) {
          return status(401, {
            message: t('errors.auth.passkeyVerificationFailed'),
          })
        }

        challenge.remove()

        return passkey
      },
      {
        detail: {
          tags: ['Auth'],
          description: 'Verify webauthn passkey registration.',
        },
        body: t.Object({
          name: t.Optional(t.String()),
          id: t.String(),
          rawId: t.String(),
          response: t.Object({
            clientDataJSON: t.String(),
            attestationObject: t.String(),
            authenticatorData: t.Optional(t.String()),
            transports: t.Optional(t.Array(t.String())),
            publicKeyAlgorithm: t.Optional(t.Any()),
            publicKey: t.Optional(t.String()),
          }),
          authenticatorAttachment: t.Optional(t.String()),
          clientExtensionResults: t.Optional(jsonObject('WebAuthn client extension outputs.')),
          type: t.String(),
        }),
      },
    )

    return app
  })

  app.group('/authenticate', (app) => {
    app.post(
      'options',
      async ({ set, cookie: { challenge } }) => {
        try {
          const options = await generateWebauthnOptions('authenticate')
          challenge.set({ value: options.challenge, ...challengeCookie })
          return options
        } catch (err) {
          set.status = 500
        }
      },
      {
        beforeHandle: signInIpLimit,
        detail: {
          tags: ['Auth'],
          summary: 'Get passkey authentication options',
          responses: { 200: jsonResponse(webauthnPrfRequestOptionsSchema, 'Authentication options; the challenge is also set as a cookie') },
        },
      },
    )

    app.post(
      '/verify',
      async ({
        body,
        cookie: { challenge },
        set,
        headers,
        status,
        t,
      }) => {
        if (!challenge.value) {
          return status(401, {
            message: t('errors.auth.challengeNotFound'),
          })
        }

        const result = await verifyPasskeyAssertion(
          body as AuthenticationResponseJSON,
          (challenge.value as string) ?? '',
        )

        if (result.rejected === 'passkey-not-found') {
          return status(401, {
            message: t('errors.auth.passkeyNotFound'),
          })
        }

        challenge.remove()

        if (result.rejected) {
          return status(401, {
            message: t('errors.auth.passkeyVerificationFailed'),
          })
        }

        const user = await recordPasskeySignIn(result.passkey, result.newCounter)
        const session = await createSession(user.id, {
          set,
          headers,
        })
        set.status = 201
        return {
          token: session.id,
          user,
        }
      },
      {
        body: t.Object({
          id: t.String(),
          rawId: t.String(),
          response: t.Object({
            authenticatorData: t.String(),
            clientDataJSON: t.String(),
            signature: t.String(),
            userHandle: t.String(),
          }),
          type: t.String(),
          clientExtensionResults: jsonObject('WebAuthn client extension outputs.'),
          authenticatorAttachment: t.String(),
        }),
        response: { 201: signedInSchema, 401: messageSchema, 429: messageSchema },
        beforeHandle: signInIpLimit,
        detail: {
          tags: ['Auth'],
          summary: 'Verify passkey authentication',
        },
      },
    )

    return app
  })

  app.use(requireAuth).get(
    '/',
    async ({ user }) => listPasskeys(user.id),
    {
      response: t.Array(passkeySummarySchema),
      detail: {
        tags: ['Auth'],
        summary: 'List all passkeys for current user',
      },
    },
  )

  app
    .use(requireAuth)
    .post(
      '/prf-assert/options',
      async ({ user }) => {
        return await generatePrfAssertionOptions(user.id)
      },
      {
        beforeHandle: prfAssertRateLimit,
        detail: {
          tags: ['Auth', 'Crypto'],
          summary:
            'Return WebAuthn authentication options with the PRF extension ' +
            "eval'd against the current user's salt, restricted to " +
            "credentials that have a wrapped-master-key slot. Used to " +
            'unwrap K_m on a new device after sign-in.',
          responses: { 200: jsonResponse(webauthnPrfRequestOptionsSchema, 'Authentication options') },
        },
      },
    )

  app
    .use(requireAuth)
    .post(
      '/:credentialId/prf-enroll/options',
      async ({ user, params, status, t }) => {
        const options = await generatePrfEnrollOptionsForCredential(
          user.id,
          params.credentialId,
        )
        if (!options) {
          return status(404, { message: t('errors.auth.passkeyNotFound') })
        }
        return options
      },
      {
        params: t.Object({ credentialId: t.String() }),
        beforeHandle: prfEnrollRateLimit,
        detail: {
          tags: ['Auth', 'Crypto'],
          summary:
            'Return WebAuthn authentication options to enable recovery on ' +
            'an already-registered passkey. Scoped to one credential; if ' +
            "the authenticator emits a PRF output, the client POSTs a new " +
            'wrapped-K_m slot for it.',
          responses: { 200: jsonResponse(webauthnPrfRequestOptionsSchema, 'Authentication options for that passkey') },
        },
      },
    )

  app.use(requireAuth).delete(
    '/:passkeyId',
    async ({ user, set, params: { passkeyId } }) => {
      await deletePasskey(user.id, passkeyId)
      set.status = 204
    },
    {
      detail: {
        tags: ['Auth'],
        summary: 'Delete a passkey',
        responses: { 204: NO_CONTENT },
      },
    },
  )

  return app
})

app.group('/sessions', (app) => {
  app.post(
    '/',
    async (context) => {
      const {
        body: { email, token, platform, model, deviceId },
        status,
        t,
      } = context
      const result = await redeemSignInCode(email, token)

      if (result.rejected === 'user-not-found') {
        return status(404, { message: t('errors.notFound.user') })
      }
      if (result.rejected) {
        return status(401, {
          message:
            result.rejected === 'expired'
              ? t('errors.auth.otpExpired')
              : t('errors.auth.invalidSession'),
        })
      }

      const watch = platform && model && deviceId ? { platform, model, deviceId } : null
      const session = await createSession(result.user.id, context, watch)

      return {
        token: session.id,
        user: result.user,
      }
    },
    {
      response: {
        200: signedInSchema,
        401: messageSchema,
        404: messageSchema,
        429: messageSchema,
      },
      beforeHandle: [signInIpLimit, codeAttemptLimit],
      detail: {
        tags: ['Auth'],
        description:
          'Sign in a user. Exchanges a passkey or one-time password for an authentication token. Limited to 10 attempts per address every 15 minutes and 30 sign-in requests per IP address a minute; past that it returns 429 with `Retry-After`.\n\n' +
          'Send `X-Session-Transport: bearer` (or any `Authorization` header) to get the token in the body only, with no cookie. ' +
          'A watch signing in on its own also sends `platform`, `model` and `deviceId`: the session shows in Sessions as that watch, ' +
          'and replaces any earlier session for the same `deviceId`.',
        parameters: [
          {
            in: 'header',
            name: 'X-Session-Transport',
            required: false,
            schema: { type: 'string', enum: ['bearer'] },
            description: '`bearer`: return the token in the body and set no cookie.',
          },
        ],
      },
      body: t.Union([
        t.Object({
          method: t.Union([t.Literal('passkey'), t.Literal('otp')]),
          email: t.String({
            format: 'email',
          }),
          // TODO: Accept 8 digit otp or server token
          token: t.String(),
          platform: t.Optional(companionDeviceFields.platform),
          model: t.Optional(companionDeviceFields.model),
          deviceId: t.Optional(companionDeviceFields.deviceId),
        }),
      ]),
    },
  )

  app.delete(
    '/',
    async ({ request, cookie, set }) => {
      await destroySession(getSessionId(request), cookie)
      set.status = 204
    },
    {
      detail: {
        tags: ['Auth'],
        description: 'Sign out a user. Ends the calling session and any watch sessions it signed in. A watch calls this to sign out on its own.',
        responses: { 204: NO_CONTENT },
      },
    },
  )

  // Every session-guarded route lives in this one `.group('')` scope, and the
  // public routes stay outside it. `.use()` applies to the whole instance it is
  // called on regardless of declaration order, so a bare `.use(requireAuth)`
  // here would also guard `current` below — which must answer 204 rather than
  // 401 when signed out, since the client polls it to decide if it is signed
  // in. `.group('')` is what contains the guard; ordering alone does not.
  // Keep `/all` and `/others` ahead of `/:sessionId` so the literal paths win.
  app.group('', (app) => {
    // `.use()` mutates and returns the same instance, but only the returned
    // reference carries the derived `user` / `session` types — bind it.
    const guarded = app.use(requireAuth)

    guarded.delete(
      '/all',
      async ({ user, cookie, set }) => {
        await destroyAllSessions(user.id)
        // Drop the current cookie too so the caller doesn't keep a stale
        // session id locally after the DB rows are gone.
        const sessionCookie = cookie['auth_session']
        if (sessionCookie) {
          sessionCookie.path = '/'
          sessionCookie.remove()
        }
        set.status = 204
      },
      {
        detail: {
          tags: ['Auth'],
          description:
            'Sign out of every device. Destroys all session rows and rotates ' +
            'every per-device wrap secret so any cached seed envelope on any ' +
            'device is immediately unusable.',
          responses: { 204: NO_CONTENT },
        },
      },
    )

    guarded.delete(
      '/others',
      async ({ user, session, body, set }) => {
        await destroyOtherSessions(user.id, session.id, body.deviceId)
        set.status = 204
      },
      {
        body: t.Object({
          deviceId: t.String({
            minLength: 8,
            maxLength: 64,
            pattern: '^[a-zA-Z0-9-]+$',
          }),
        }),
        detail: {
          tags: ['Auth'],
          description:
            "Sign out of every OTHER device. Keeps the caller's session " +
            "and wrap secret intact; rotates every other device's wrap " +
            'secret and deletes every other session row.',
          responses: { 204: NO_CONTENT },
        },
      },
    )

    guarded.post(
      '/companion',
      async ({ user, session, body, status, t }) => {
        const grant = await createCompanionSession(user.id, session.id, body)
        if (!grant) return status(403, { message: t('errors.auth.companionNotAllowed') })
        return status(201, grant)
      },
      {
        beforeHandle: companionLimit,
        body: t.Object({
          ...companionDeviceFields,
          appVersion: t.String({ minLength: 1, maxLength: 32, description: 'The watch app version.' }),
        }),
        response: { 201: companionGrantSchema, 403: messageSchema, 429: messageSchema },
        detail: {
          tags: ['Auth'],
          summary: 'Create a session for a paired watch',
          description:
            "Called by the phone app to sign its paired watch in. The new session is a child of the caller's: " +
            'revoking or signing out the phone\'s session signs the watch out too. Companion sessions can\'t create ' +
            'further companion sessions.\n\n' +
            'Bearer only; no cookie is set. One live session per `deviceId`: a new one revokes the old. ' +
            'Answers 403 when the caller is a companion session, an API token or an OAuth token. ' +
            'Limited to 10 an hour per user; past that it returns 429 with `Retry-After`.',
        },
      },
    )

    guarded.get(
      'current/permissions',
      async ({ user }) => getSessionAccess(user.id),
      {
        detail: {
          tags: ['Auth'],
          summary: 'Get current session permissions',
          responses: { 200: jsonResponse(sessionAccessSchema, "The caller's permissions, roles and subscription") },
        },
      },
    )

    guarded.put(
      'current/key-scope',
      async ({ session, body, set, status, t }) => {
        if (!(await setSessionKeyScope(session.id, body.scope))) {
          return status(403, { message: t('errors.auth.keyScopeWatchOnly') })
        }
        set.status = 204
      },
      {
        body: t.Object({
          scope: t.Nullable(t.UnionEnum(SESSION_KEY_SCOPES, { description: '`watch-read`, or null once the keys are wiped.' })),
        }),
        response: { 403: messageSchema },
        detail: {
          tags: ['Auth'],
          summary: 'Record the keys a watch holds',
          responses: { 204: NO_CONTENT },
          description:
            'Called by a watch after it stores, or wipes, the read keys its phone sent over the paired link (31m): ' +
            'the user\'s encryption key, personal and metadata keys and collection keys, never the seed or signing key. ' +
            'The keys themselves never reach the server. `GET /auth/sessions` then shows the watch with `keyScope: "watch-read"`. ' +
            'Answers 403 for any session that isn\'t a watch\'s.',
        },
      },
    )

    guarded.get(
      '/',
      async ({ user, request }) =>
        listSessionSummaries(user.id, getSessionId(request)),
      {
        response: t.Array(
          t.Object({
            id: t.String(),
            current: t.Boolean(),
            createdAt: t.Date(),
            expiresAt: t.Date(),
            ipv4: t.Nullable(t.String()),
            userAgent: t.Nullable(t.String()),
            platform: t.Nullable(
              t.UnionEnum(COMPANION_PLATFORMS, { description: "Set only on a paired watch's session." }),
            ),
            model: t.Nullable(t.String({ description: "The watch model; set only on a paired watch's session." })),
            keyScope: t.Nullable(
              t.UnionEnum(SESSION_KEY_SCOPES, { description: '`watch-read` while a watch holds the user\'s read keys.' }),
            ),
          }),
        ),
        detail: {
          tags: ['Auth'],
          summary: 'Get all sessions for current user',
          description:
            'Each `id` is a hash of the session, never the session token itself. ' +
            'A paired watch\'s session carries `platform` (`watchos` or `wearos`) and `model`; both are null for every other session. ' +
            '`keyScope` is `watch-read` while that watch can read private data.',
        },
      },
    )

    guarded.delete(
      '/:sessionId',
      async ({ set, user, params: { sessionId } }) => {
        await revokeSession(user.id, sessionId)
        return (set.status = 204)
      },
      {
        params: t.Object({ sessionId: t.String() }),
        detail: {
          tags: ['Auth'],
          summary: 'Delete a session',
          description:
            'Takes the `id` returned by `GET /auth/sessions`. Ending a session also ends the watch sessions it signed in.',
          responses: { 204: NO_CONTENT },
        },
      },
    )

    return app
  })

  app.use(getSession).get(
    'current',
    async ({ user, set, request }) => {
      if (!user) {
        set.status = 204
        return null
      }

      const bearer = request.headers.get('Authorization')?.startsWith('Bearer ')
      const { user: me, subscription } = await getCurrentAccount(user.id)

      return {
        user: me,
        ...(bearer && { token: getSessionId(request) }),
        subscription,
      }
    },
    {
      response: {
        200: t.Object({
          user: sessionUserSchema,
          token: t.Optional(t.Nullable(t.String())),
          subscription: t.Object({
            isPremium: t.Boolean(),
            isBasic: t.Boolean(),
            hasSubscription: t.Boolean(),
            tier: t.Union([t.Literal('free'), t.Literal('basic'), t.Literal('premium')]),
          }),
        }),
        204: t.Null(),
      },
      detail: {
        tags: ['Auth', 'Users'],
        description:
          'The current user. `token` is echoed only to bearer-authenticated clients.',
      },
    },
  )

  return app
})

export default app
