/**
 * What the auth routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t } from 'elysia'
import type { SessionUser } from '../../types/user.types'
import type { getSessionAccess } from '../../services/auth/current-account.service'
import { inSync, type InSync } from '../api-docs.schemas'
import { subscriptionSchema, userSchema, webauthnRequestOptionsSchema } from '../user/user.schemas'

const { id, email, firstName, lastName, alias, picture, onboardingCompletedAt } = userSchema.properties
export const sessionUserSchema = t.Object({ id, email, firstName, lastName, alias, picture, onboardingCompletedAt })
inSync<InSync<typeof sessionUserSchema, SessionUser>>()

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

export const sessionAccessSchema = t.Object({
  permissions: t.Array(t.String(), { description: 'Permission ids.' }),
  subscription: subscriptionSchema,
  roles: t.Array(t.String(), { description: 'Role ids.' }),
})
inSync<InSync<typeof sessionAccessSchema, Awaited<ReturnType<typeof getSessionAccess>>>>()

export { jsonResponse } from '../../types/api-response.types'
