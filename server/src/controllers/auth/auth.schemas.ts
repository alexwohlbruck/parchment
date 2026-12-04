/**
 * What the auth routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t } from 'elysia'
import type { Passkey } from '../../schema/passkeys.schema'
import type { SessionUser } from '../../types/user.types'
import type { getCurrentAccount, getSessionAccess } from '../../services/auth/current-account.service'
import { inSync, timestamp, type InSync } from '../api-docs.schemas'
import { subscriptionSchema, userSchema, webauthnRequestOptionsSchema } from '../user/user.schemas'

const { id, email, firstName, lastName, alias, picture, onboardingCompletedAt } = userSchema.properties
export const sessionUserSchema = t.Object({ id, email, firstName, lastName, alias, picture, onboardingCompletedAt })
inSync<InSync<typeof sessionUserSchema, SessionUser>>()

const passkeyFields = {
  id: t.String({ description: 'The WebAuthn credential id.' }),
  name: t.String(),
  userId: t.String(),
  counter: t.Number(),
  deviceType: t.String(),
  backedUp: t.Boolean(),
  transports: t.String({ description: 'Comma-separated authenticator transports.' }),
  createdAt: timestamp(),
}

export const registeredPasskeySchema = t.Object(passkeyFields)
inSync<InSync<typeof registeredPasskeySchema, Omit<Passkey, 'publicKey'>>>()

export const passkeySchema = t.Object({
  ...passkeyFields,
  publicKey: t.String({ description: 'COSE public key, base64.' }),
})
inSync<InSync<typeof passkeySchema, Passkey>>()

const prfExtension = t.Object(
  { prf: t.Object({ eval: t.Object({ first: t.String({ description: 'PRF salt, base64url.' }) }) }) },
  { additionalProperties: true },
)

export const webauthnCreationOptionsSchema = t.Object(
  {
    challenge: t.String(),
    rp: t.Object({}, { additionalProperties: true }),
    user: t.Object({}, { additionalProperties: true }),
    pubKeyCredParams: t.Array(t.Object({}, { additionalProperties: true })),
    timeout: t.Optional(t.Number()),
    excludeCredentials: t.Optional(t.Array(t.Object({}, { additionalProperties: true }))),
    authenticatorSelection: t.Optional(t.Object({}, { additionalProperties: true })),
    attestation: t.Optional(t.String()),
    extensions: prfExtension,
  },
  { additionalProperties: true, description: 'WebAuthn `PublicKeyCredentialCreationOptionsJSON`, asking for a PRF evaluation.' },
)

export const webauthnPrfRequestOptionsSchema = t.Object(
  { ...webauthnRequestOptionsSchema.properties, extensions: prfExtension },
  { additionalProperties: true, description: 'WebAuthn `PublicKeyCredentialRequestOptionsJSON`, asking for a PRF evaluation.' },
)

export const signInSchema = t.Object({
  token: t.String({ description: 'The session token; also set as the `auth_session` cookie.' }),
  user: sessionUserSchema,
})
inSync<InSync<typeof signInSchema, { token: string; user: SessionUser }>>()

export const currentAccountSchema = t.Object({
  user: sessionUserSchema,
  token: t.Optional(t.String({ description: 'Echoed only to bearer-authenticated clients.' })),
  subscription: subscriptionSchema,
})
inSync<
  InSync<typeof currentAccountSchema, Awaited<ReturnType<typeof getCurrentAccount>> & { token?: string }>
>()

export const sessionAccessSchema = t.Object({
  permissions: t.Array(t.String(), { description: 'Permission ids.' }),
  subscription: subscriptionSchema,
  roles: t.Array(t.String(), { description: 'Role ids.' }),
})
inSync<InSync<typeof sessionAccessSchema, Awaited<ReturnType<typeof getSessionAccess>>>>()

export { jsonResponse } from '../../types/api-response.types'
