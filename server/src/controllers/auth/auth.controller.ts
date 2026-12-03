import type { SessionSummary } from '../../types/auth.types'
import Elysia, { t } from 'elysia'
import { and, eq, desc } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import {
  getSession,
  requireAuth,
  getSessionId,
} from '../../middleware/auth.middleware'
import { origins } from '../../config'
import { Passkey, passkeys } from '../../schema/passkeys.schema'
import { sessions } from '../../schema/sessions.schema'
import { closeSessions } from '../../services/realtime/registry.service'
import { sendEmailVerificationCode } from '../../services/auth/auth.service'
import { getPermissions, getRoles } from '../../services/auth/permissions.service'
import { generateWebauthnOptions, generatePrfAssertionOptions, generatePrfEnrollOptionsForCredential, rpID } from '../../services/auth/webauthn-options.service'
import { createSession, destroySession, destroyAllSessions, destroyOtherSessions } from '../../services/auth/session.service'
import {
  fetchUser,
  fetchUserByEmail,
  createOpenRegistrationUser,
  hasUsers,
} from '../../services/user/user.service'
import {
  createServerToken,
  validateServerToken,
} from '../../services/auth/token.service'
import {
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
} from '@simplewebauthn/server'
import type {
  AuthenticationResponseJSON,
  AuthenticatorTransportFuture,
  RegistrationResponseJSON,
} from '@simplewebauthn/types'
import { billing, registrationMode } from '../../config'
import { getSubscriptionStatus } from '../../services/billing/subscription.service'
import {
  byEmail,
  byIp,
  makeUserRateLimit,
  rateLimitHandler,
} from '../../middleware/rate-limit.middleware'
import { passkeyNameFromAAGUID } from '../../lib/auth/passkey-aaguid'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { publicSessionId } from '../../lib/auth/public-session-id'

// Rate limits on the PRF-options endpoints. These hand out WebAuthn
// challenges that an attacker with a valid session cookie could
// otherwise burn in a loop (either to waste authenticator state or as
// part of a side-channel probe). Keep both well under the expected
// per-user ceiling of "one tap every few seconds."
const prfAssertRateLimit = makeUserRateLimit({
  name: 'prf-assert-options',
  limit: 30,
  windowMs: 60_000,
})
const prfEnrollRateLimit = makeUserRateLimit({
  name: 'prf-enroll-options',
  limit: 30,
  windowMs: 60_000,
})

const FIFTEEN_MINUTES = 15 * 60_000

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

/** The fixed OTP for the store-review tester account, or null when the bypass is off. */
function appTesterCode(email: string): string | null {
  const { APP_TESTER_EMAIL: testerEmail, APP_TESTER_CODE: code } = process.env
  if (!testerEmail || !code || !/^\d{8}$/.test(code)) return null
  return email === testerEmail ? code : null
}

app.post(
  '/verify',
  async ({ body: { email }, set, status, t, language }) => {
    let user = await fetchUserByEmail(email)

    if (!user) {
      if (registrationMode === 'invite') {
        const hasAnyUsers = await hasUsers()
        if (hasAnyUsers) {
          return status(404, { message: t('errors.notFound.user') })
        }
      }
      user = await createOpenRegistrationUser(email)
    }

    const testerCode = appTesterCode(user.email)
    const isAppTester = testerCode !== null

    const verificationCode = await createServerToken(
      'otp',
      user.id,
      testerCode ?? undefined,
    )
    const emailSuccess = isAppTester
      ? true
      : await sendEmailVerificationCode(
          user.email,
          verificationCode,
          user.id,
          language,
        )

    if (emailSuccess) {
      set.status = 201
    } else {
      set.status = 500
    }
  },
  {
    beforeHandle: [signInIpLimit, codeRequestLimit],
    detail: {
      tags: ['Auth'],
      description:
        'Verify an email address by requesting a one-time password. The code is valid for 15 minutes and is single-use. Limited to 5 codes per address every 15 minutes and 30 sign-in requests per IP address a minute; past that it returns 429 with `Retry-After`.',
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
        },
      },
    )

    app.use(requireAuth).post(
      '/verify',
      async ({ body, set, user, cookie: { challenge }, status, t, request }) => {
        if (!user) return (set.status = 401)
        if (!challenge.value) return (set.status = 400) // TODO: Check this is how to break out with error in Elysia, make better error

        const payload = body as RegistrationResponseJSON & { name?: string }

        const verification = await verifyRegistrationResponse({
          response: payload,
          expectedChallenge: (challenge.value as string) ?? '',
          expectedOrigin: (origins.clientOrigin as string) ?? '',
          expectedRPID: rpID,
          requireUserVerification: true,
        })

        if (!verification.verified) {
          return status(401, {
            message: t('errors.auth.passkeyVerificationFailed'),
          })
        }

        const { registrationInfo } = verification

        if (!registrationInfo) {
          return status(401, {
            message: t('errors.auth.passkeyVerificationFailed'),
          })
        }

        const {
          credentialID,
          credentialPublicKey,
          counter,
          credentialDeviceType,
          credentialBackedUp,
          aaguid,
        } = registrationInfo

        // Auto-name the passkey from its AAGUID (identifies the
        // authenticator make — "iCloud Keychain", "1Password", etc.) so
        // the user never has to think up a name. Falls back to
        // "{OS} · {Browser}" if the AAGUID is unknown. The client can
        // still override by passing `name`, but the UI stopped prompting
        // as of the "auto-name passkeys" change.
        const derivedName = passkeyNameFromAAGUID(
          aaguid,
          request.headers.get('user-agent') ?? undefined,
        )
        const finalName = payload.name?.trim() || derivedName

        const passkey: Partial<Passkey> = (
          await db
            .insert(passkeys)
            .values({
              id: credentialID,
              name: finalName,
              publicKey: Buffer.from(credentialPublicKey).toString('base64'),
              userId: user.id,
              counter,
              deviceType: credentialDeviceType,
              backedUp: credentialBackedUp,
              transports: body.response.transports,
            })
            .returning()
        )[0]

        // TODO: Find way to automatically hide sensitive fields
        delete passkey.publicKey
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
            transports: t.Optional(t.Any()),
            publicKeyAlgorithm: t.Optional(t.Any()),
            publicKey: t.Optional(t.String()),
          }),
          authenticatorAttachment: t.Any(),
          clientExtensionResults: t.Optional(t.Any()),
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

        const passkey = (
          await db.select().from(passkeys).where(eq(passkeys.id, body.id))
        )[0]

        if (!passkey) {
          return status(401, {
            message: t('errors.auth.passkeyNotFound'),
          })
        }

        const verification = await verifyAuthenticationResponse({
          response: body as AuthenticationResponseJSON,
          expectedChallenge: (challenge.value as string) ?? '',
          expectedOrigin: origins.clientOrigin ?? '',
          expectedRPID: rpID,
          authenticator: {
            credentialID: passkey.id,
            credentialPublicKey: Buffer.from(passkey.publicKey, 'base64'),
            counter: passkey.counter,
            transports: passkey.transports.split(
              ',',
            ) as AuthenticatorTransportFuture[],
          },
        })

        challenge.remove()

        if (verification.verified) {
          await db
            .update(passkeys)
            .set({ counter: verification.authenticationInfo.newCounter })
            .where(eq(passkeys.id, passkey.id))
          const user = await fetchUser(passkey.userId)
          const session = await createSession(user.id, {
            set,
            headers,
          })
          set.status = 201
          return {
            token: session.id,
            user,
          }
        }

        return status(401, {
          message: t('errors.auth.passkeyVerificationFailed'),
        })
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
          clientExtensionResults: t.Any(),
          authenticatorAttachment: t.String(),
        }),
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
    async ({ user }) => {
      return db.select().from(passkeys).where(eq(passkeys.userId, user.id))
    },
    {
      detail: {
        tags: ['Auth'],
        summary: 'List all passkeys for current user',
      },
    },
  )

  app
    .use(requireAuth)
    .use(prfAssertRateLimit)
    .post(
      '/prf-assert/options',
      async ({ user }) => {
        return await generatePrfAssertionOptions(user.id)
      },
      {
        detail: {
          tags: ['Auth', 'Crypto'],
          summary:
            'Return WebAuthn authentication options with the PRF extension ' +
            "eval'd against the current user's salt, restricted to " +
            "credentials that have a wrapped-master-key slot. Used to " +
            'unwrap K_m on a new device after sign-in.',
        },
      },
    )

  app
    .use(requireAuth)
    .use(prfEnrollRateLimit)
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
        detail: {
          tags: ['Auth', 'Crypto'],
          summary:
            'Return WebAuthn authentication options to enable recovery on ' +
            'an already-registered passkey. Scoped to one credential; if ' +
            "the authenticator emits a PRF output, the client POSTs a new " +
            'wrapped-K_m slot for it.',
        },
      },
    )

  app.use(requireAuth).delete(
    '/:passkeyId',
    async ({ user, set, params: { passkeyId } }) => {
      await db
        .delete(passkeys)
        .where(and(eq(passkeys.id, passkeyId), eq(passkeys.userId, user.id)))
      set.status = 204
    },
    {
      detail: {
        tags: ['Auth'],
        summary: 'Delete a passkey',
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
        body: { email, token },
        status,
        t,
      } = context
      const user = await fetchUserByEmail(email)

      if (!user) {
        return status(404, { message: t('errors.notFound.user') })
      }

      const validation = await validateServerToken(token, 'otp', user.id)

      if (validation !== 'valid')
        return status(401, {
          message:
            validation === 'expired'
              ? t('errors.auth.otpExpired')
              : t('errors.auth.invalidSession'),
        })

      const session = await createSession(user.id, context)

      return {
        token: session.id,
        user,
      }
    },
    {
      beforeHandle: [signInIpLimit, codeAttemptLimit],
      detail: {
        tags: ['Auth'],
        description:
          'Sign in a user. Exchanges a passkey or one-time password for an authentication token. Limited to 10 attempts per address every 15 minutes and 30 sign-in requests per IP address a minute; past that it returns 429 with `Retry-After`.',
      },
      body: t.Union([
        t.Object({
          method: t.Union([t.Literal('passkey'), t.Literal('otp')]),
          email: t.String({
            format: 'email',
          }),
          // TODO: Accept 8 digit otp or server token
          token: t.String(),
        }),
      ]),
    },
  )

  app.delete(
    '/',
    async ({ cookie, set }) => {
      destroySession(cookie)
      set.status = 204
    },
    {
      detail: {
        tags: ['Auth'],
        description: 'Sign out a user.',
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
        },
      },
    )

    guarded.get(
      'current/permissions',
      async ({ user }) => {
        const [permissions, subscription, userRoles] = await Promise.all([
          getPermissions(user.id),
          billing.enabled
            ? getSubscriptionStatus(user.id)
            : { isPremium: true, isBasic: false, hasSubscription: false, tier: 'premium' as const },
          getRoles(user.id),
        ])
        return { permissions, subscription, roles: userRoles.map((r) => r.id) }
      },
      {
        detail: {
          tags: ['Auth'],
          summary: 'Get current session permissions',
        },
      },
    )

    guarded.get(
      '/',
      async ({ user, request }) => {
        const currentId = getSessionId(request)
        const rows = await db
          .select()
          .from(sessions)
          .where(eq(sessions.userId, user.id))
          .orderBy(desc(sessions.createdAt))
        return rows.map(({ id, createdAt, expiresAt, ipv4, userAgent }): SessionSummary => ({
          id: publicSessionId(id),
          current: id === currentId,
          createdAt,
          expiresAt,
          ipv4,
          userAgent,
        }))
      },
      {
        response: t.Array(
          t.Object({
            id: t.String(),
            current: t.Boolean(),
            createdAt: t.Date(),
            expiresAt: t.Date(),
            ipv4: t.Nullable(t.String()),
            userAgent: t.Nullable(t.String()),
          }),
        ),
        detail: {
          tags: ['Auth'],
          summary: 'Get all sessions for current user',
          description:
            'Each `id` is a hash of the session, never the session token itself.',
        },
      },
    )

    guarded.delete(
      '/:sessionId',
      async ({ set, user, params: { sessionId } }) => {
        const rows = await db
          .select({ id: sessions.id })
          .from(sessions)
          .where(eq(sessions.userId, user.id))
        const target = rows.find((row) => publicSessionId(row.id) === sessionId)
        if (target) {
          await db
            .delete(sessions)
            .where(and(eq(sessions.id, target.id), eq(sessions.userId, user.id)))
          closeSessions([target.id])
        }
        return (set.status = 204)
      },
      {
        params: t.Object({ sessionId: t.String() }),
        detail: {
          tags: ['Auth'],
          summary: 'Delete a session',
          description: 'Takes the `id` returned by `GET /auth/sessions`.',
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
      const me = (await db.select().from(users).where(eq(users.id, user.id)))[0]

      const subscription = billing.enabled
        ? await getSubscriptionStatus(user.id)
        : { isPremium: true, isBasic: false, hasSubscription: false, tier: 'premium' as const }

      return {
        user: me,
        ...(bearer && { token: getSessionId(request) }),
        subscription,
      }
    },
    {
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
