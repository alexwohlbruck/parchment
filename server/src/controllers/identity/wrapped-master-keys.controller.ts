import Elysia, { t, status } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import {
  deleteWrappedKeySlot,
  listWrappedKeySlots,
  markWrappedKeySlotUsed,
  upsertWrappedKeySlot,
} from '../../services/identity/wrapped-master-keys.service'
import { NO_CONTENT } from '../../types/api-response.types'
import { jsonResponse, successSchema, wrappedKeySlotsSchema } from './identity.schemas'

// The rows are opaque to the server: clients verify `slotSignature` with the
// user's Ed25519 public key before trusting `wrappedKm`.

const app = new Elysia({ prefix: '/users' })

app.use(requireAuth).get(
  '/me/wrapped-keys',
  async ({ user }) => {
    const rows = await listWrappedKeySlots(user.id)
    return { slots: rows }
  },
  {
    detail: {
      tags: ['WrappedKeys'],
      description: 'List passkey-PRF slots for the current user',
      responses: { 200: jsonResponse(wrappedKeySlotsSchema, "The caller's slots") },
    },
  },
)

app.use(requireAuth).post(
  '/me/wrapped-keys',
  async ({ user, body, set }) => {
    await upsertWrappedKeySlot(user.id, body)
    set.status = 201
    return { success: true }
  },
  {
    body: t.Object({
      credentialId: t.String(),
      wrappedKm: t.String(),
      slotSignature: t.String(),
      wrapAlgo: t.Optional(t.String()),
    }),
    detail: {
      tags: ['WrappedKeys'],
      description: 'Upsert a passkey-PRF slot for the current user',
      responses: { 201: jsonResponse(successSchema, 'The slot was stored') },
    },
  },
)

app.use(requireAuth).delete(
  '/me/wrapped-keys/:credentialId',
  async ({ user, params }) => {
    await deleteWrappedKeySlot(user.id, params.credentialId)
    return status(204)
  },
  {
    params: t.Object({ credentialId: t.String() }),
    detail: {
      tags: ['WrappedKeys'],
      description: 'Delete a passkey-PRF slot',
      responses: { 204: NO_CONTENT },
    },
  },
)

app.use(requireAuth).post(
  '/me/wrapped-keys/:credentialId/used',
  async ({ user, params }) => {
    await markWrappedKeySlotUsed(user.id, params.credentialId)
    return status(204)
  },
  {
    params: t.Object({ credentialId: t.String() }),
    detail: {
      tags: ['WrappedKeys'],
      description: 'Mark a slot used (updates lastUsedAt)',
      responses: { 204: NO_CONTENT },
    },
  },
)

export default app
