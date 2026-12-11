/**
 * What the auth routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t } from 'elysia'
import type { SessionUser } from '../../types/user.types'
import type { getSessionAccess } from '../../services/auth/current-account.service'
import { COMPANION_PLATFORMS } from '../../lib/auth/companion-device'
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

export const companionDeviceFields = {
  platform: t.UnionEnum(COMPANION_PLATFORMS, { description: 'The watch platform.' }),
  model: t.String({ minLength: 1, maxLength: 64, description: 'The watch model, e.g. `Watch7,5` or `Pixel Watch 3`.' }),
  deviceId: t.String({ format: 'uuid', description: "The watch's own device id. A new session for it replaces the old one." }),
}

export const companionGrantSchema = t.Object({
  token: t.String({ description: "The watch's bearer token. Send it as `Authorization: Bearer`." }),
  expiresAt: t.Date(),
  sessionId: t.String({ description: 'The session as `GET /auth/sessions` lists it, never the token.' }),
})
