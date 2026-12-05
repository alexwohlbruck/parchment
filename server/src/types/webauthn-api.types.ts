import { t } from 'elysia'
import { jsonObject } from './api-response.types'

/** A passkey assertion as `navigator.credentials.get()` serialises it (WebAuthn `AuthenticationResponseJSON`). */
export const PasskeyAssertionSchema = t.Object({
  id: t.String(),
  rawId: t.String(),
  type: t.String(),
  response: t.Object({
    authenticatorData: t.String(),
    clientDataJSON: t.String(),
    signature: t.String(),
    userHandle: t.Optional(t.String()),
  }),
  clientExtensionResults: t.Optional(jsonObject('WebAuthn client extension outputs.')),
  authenticatorAttachment: t.Optional(t.String()),
})
