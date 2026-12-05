/**
 * What the identity routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t } from 'elysia'
import type { WrappedMasterKey } from '../../schema/wrapped-master-keys.schema'
import type { PersonalBlobValue, listPersonalBlobTypes } from '../../services/user/personal-blob.service'
import { inSync, nullable, timestamp, type InSync } from '../api-docs.schemas'

export const wrappedKeySlotsSchema = t.Object({
  slots: t.Array(
    t.Object({
      userId: t.String(),
      credentialId: t.String({ description: 'The passkey whose PRF output wraps the key.' }),
      wrappedKm: t.String({ description: 'The master key, encrypted; base64.' }),
      wrapAlgo: t.String(),
      slotSignature: t.String({ description: "Ed25519 signature by the user's identity key; verify before unwrapping." }),
      createdAt: timestamp(),
      lastUsedAt: nullable(timestamp()),
    }),
  ),
})
inSync<InSync<typeof wrappedKeySlotsSchema, { slots: WrappedMasterKey[] }>>()

export const successSchema = t.Object({ success: t.Literal(true) })

export const personalBlobTypesSchema = t.Object({
  blobs: t.Array(t.Object({ blobType: t.String(), kmVersion: t.Number() })),
})
inSync<
  InSync<typeof personalBlobTypesSchema, { blobs: Awaited<ReturnType<typeof listPersonalBlobTypes>> }>
>()

export const personalBlobSchema = t.Object({
  encryptedBlob: t.String({ description: 'Ciphertext envelope, base64.' }),
  nonce: t.String({ description: 'Legacy; current envelopes carry their own nonce.' }),
  kmVersion: t.Number({ description: 'The master-key version the blob was sealed under.' }),
  updatedAt: timestamp(),
})
inSync<InSync<typeof personalBlobSchema, PersonalBlobValue>>()

export const wrapSecretSchema = t.Object({ secret: t.String({ description: 'Base64.' }) })

export { jsonResponse } from '../../types/api-response.types'
