import Elysia, { t, status } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import {
  cancelTransferSession,
  consumeTransferSession,
  createTransferSession,
  recentTransferSessionCount,
  uploadSealedSeed,
  type TransferSessionProblem,
} from '../../services/identity/device-transfer.service'
import { NO_CONTENT } from '../../types/api-response.types'

// The server relays an E2EE-sealed seed between two devices and can never
// decrypt it. Sessions are limited per user per hour, counted from rows that
// outlive cancel and consume, so neither frees a slot early.

const app = new Elysia().use(i18nPlugin)

const RATE_LIMIT_MAX_SESSIONS = 3

const PROBLEM_RESPONSES = {
  'not-found': { code: 404, key: 'errors.deviceTransfer.sessionNotFound' },
  'not-yours': { code: 403, key: 'errors.deviceTransfer.sessionNotYours' },
  consumed: { code: 410, key: 'errors.deviceTransfer.sessionConsumed' },
  expired: { code: 410, key: 'errors.deviceTransfer.sessionExpired' },
  'already-uploaded': { code: 409, key: 'errors.deviceTransfer.payloadAlreadyUploaded' },
  'not-uploaded': { code: 425, key: 'errors.deviceTransfer.payloadNotUploaded' },
} as const satisfies Record<TransferSessionProblem, { code: number; key: string }>

app.use(requireAuth).post(
  '/device-transfer',
  async ({ user, body, status }) => {
    const count = await recentTransferSessionCount(user.id)
    if (count >= RATE_LIMIT_MAX_SESSIONS) {
      return status(429, {
        message: `Too many transfer sessions this hour (max ${RATE_LIMIT_MAX_SESSIONS})`,
      })
    }

    return createTransferSession(user.id, body.receiverEphemeralPub)
  },
  {
    body: t.Object({
      receiverEphemeralPub: t.String(),
    }),
    detail: {
      tags: ['DeviceTransfer'],
      description: 'Create a device-to-device transfer session (receiver side)',
    },
  },
)

// The sender's app has confirmed the SAS match and captured consent before this call.
app.use(requireAuth).post(
  '/device-transfer/:id/upload',
  async ({ user, params, body, status, t }) => {
    const problem = await uploadSealedSeed(params.id, user.id, body)
    if (!problem) return status(204)

    const { code, key } = PROBLEM_RESPONSES[problem]
    return status(code, { message: t(key) })
  },
  {
    params: t.Object({ id: t.String() }),
    body: t.Object({
      senderEphemeralPub: t.String(),
      sealedSeed: t.String(),
      senderSignature: t.String(),
    }),
    detail: {
      tags: ['DeviceTransfer'],
      description: 'Upload sealed seed payload (sender side)',
      responses: { 204: NO_CONTENT },
    },
  },
)

app.use(requireAuth).get(
  '/device-transfer/:id',
  async ({ user, params, status, t }) => {
    const result = await consumeTransferSession(params.id, user.id)
    if ('transfer' in result) return result.transfer

    const { code, key } = PROBLEM_RESPONSES[result.problem]
    return status(code, { message: t(key) })
  },
  {
    params: t.Object({ id: t.String() }),
    detail: {
      tags: ['DeviceTransfer'],
      description: 'Fetch sealed payload (one-shot, receiver side)',
    },
  },
)

app.use(requireAuth).delete(
  '/device-transfer/:id',
  async ({ user, params }) => {
    await cancelTransferSession(params.id, user.id)
    return status(204)
  },
  {
    params: t.Object({ id: t.String() }),
    detail: {
      tags: ['DeviceTransfer'],
      description:
        'Cancel a device-transfer session. Empties it rather than deleting ' +
        'it, so it still counts toward the hourly limit.',
      responses: { 204: NO_CONTENT },
    },
  },
)

export default app
