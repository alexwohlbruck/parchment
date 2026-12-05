import Elysia, { t, status } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import {
  getPersonalBlob,
  putPersonalBlob,
  StaleKmVersion,
  deletePersonalBlob,
  listPersonalBlobTypes,
} from '../../services/user/personal-blob.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { publish } from '../../services/realtime/event-bus.service'
import { INTEGRATION_CONFIG_BLOB_PREFIX } from '../../services/integrations/integrations.service'
import { BLOB, KEY_VERSION, NONCE } from '../../types/payload-limits.types'
import { NO_CONTENT } from '../../types/api-response.types'
import { jsonResponse, personalBlobSchema, personalBlobTypesSchema } from './identity.schemas'

// A blob write under integration-config:* IS an integration edit (user-e2ee
// configs live here, not in the integrations table) — notify the user's
// other devices just like the integrations endpoints do.
function emitIfIntegrationConfig(userId: string, blobType: string): void {
  if (!blobType.startsWith(INTEGRATION_CONFIG_BLOB_PREFIX)) return
  publish(
    'integration:updated',
    { integrationId: blobType.slice(INTEGRATION_CONFIG_BLOB_PREFIX.length) },
    { localUserIds: [userId], remoteHandles: [] },
  )
}

/**
 * Personal-blob storage.
 *
 * Opaque container for client-encrypted data keyed by blobType.
 * The server doesn't know or care what's inside.
 */
const app = new Elysia().use(i18nPlugin)

// One instance per permission: a guard .use()d on `app` would also gate the
// routes registered before it.
const reader = new Elysia().use(permissions(PermissionId.LIBRARY_READ))
const writer = new Elysia().use(permissions(PermissionId.LIBRARY_WRITE))

const ALLOWED_TYPE_PATTERN = /^[a-zA-Z0-9._:-]{1,64}$/

reader.get(
  '/me/blobs',
  async ({ user }) => {
    const rows = await listPersonalBlobTypes(user.id)
    return { blobs: rows }
  },
  {
    detail: {
      tags: ['PersonalBlob'],
      description:
        'List every personal-blob type the caller has stored, plus its ' +
        'current kmVersion. Used by the client-side rotation orchestrator.',
      responses: { 200: jsonResponse(personalBlobTypesSchema, 'Every blob type the caller has stored') },
    },
  },
)

reader.get(
  '/me/blobs/:type',
  async ({ user, params: { type }, status, t }) => {
    if (!ALLOWED_TYPE_PATTERN.test(type)) {
      return status(400, { message: t('errors.personalBlob.invalidType') })
    }
    const blob = await getPersonalBlob(user.id, type)
    // A personal blob is a singleton-per-user slot; "not stored yet" is an
    // empty slot, not a missing resource. Return 204 (No Content) so clients
    // (and the network tab) don't treat a fresh/never-synced blob as an error.
    if (!blob) return status(204)
    return blob
  },
  {
    params: t.Object({ type: t.String() }),
    detail: {
      tags: ['PersonalBlob'],
      description:
        'Get a client-encrypted personal blob by type. Returns 204 (No ' +
        'Content) when the caller has no blob of that type yet.',
      responses: {
        200: jsonResponse(personalBlobSchema, 'The blob'),
        204: { description: 'No blob of this type is stored yet; no body' },
      },
    },
  },
)

writer.put(
  '/me/blobs/:type',
  async ({ user, params: { type }, body, status, t }) => {
    if (!ALLOWED_TYPE_PATTERN.test(type)) {
      return status(400, { message: t('errors.personalBlob.invalidType') })
    }
    try {
      await putPersonalBlob(user.id, type, {
        encryptedBlob: body.encryptedBlob,
        nonce: body.nonce ?? '',
        kmVersion: body.kmVersion ?? 1,
      })
    } catch (err) {
      if (err instanceof StaleKmVersion) {
        return status(409, { message: err.message, kmVersion: err.current })
      }
      throw err
    }
    emitIfIntegrationConfig(user.id, type)
    return status(204)
  },
  {
    params: t.Object({ type: t.String() }),
    body: t.Object({
      encryptedBlob: BLOB,
      nonce: t.Optional(NONCE),
      kmVersion: t.Optional(KEY_VERSION),
    }),
    detail: {
      tags: ['PersonalBlob'],
      description:
        'Upsert a client-encrypted personal blob by type. `kmVersion` is the ' +
        'master-key version the blob was sealed under (default 1); 409 when ' +
        "it isn't the account's current version, so a device holding a " +
        'rotated-out seed cannot overwrite data sealed under the new one.',
      responses: { 204: NO_CONTENT },
    },
  },
)

writer.delete(
  '/me/blobs/:type',
  async ({ user, params: { type }, status, t }) => {
    if (!ALLOWED_TYPE_PATTERN.test(type)) {
      return status(400, { message: t('errors.personalBlob.invalidType') })
    }
    await deletePersonalBlob(user.id, type)
    return status(204)
  },
  {
    params: t.Object({ type: t.String() }),
    detail: {
      tags: ['PersonalBlob'],
      description: 'Delete a client-encrypted personal blob by type',
      responses: { 204: NO_CONTENT },
    },
  },
)

const blobs = app.use(reader).use(writer)

// Served under /users/me/blobs; /me/blobs stays as a deprecated alias for older clients.
export default new Elysia()
  .use(new Elysia({ prefix: '/users' }).use(blobs))
  .use(new Elysia({ detail: { deprecated: true } }).use(blobs))
