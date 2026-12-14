import Elysia, { t } from 'elysia'
import { resolveLocalUser, processFederationMessage } from '../../services/federation/federation.service'
import { type FederationMessage } from '../../types/federation.types'
import {
  buildServerManifest,
  getSupportedProtocolVersions,
} from '../../lib/federation/server-identity'
import {
  verifyInboundRequest,
  getOurServerId,
} from '../../services/federation/federation-auth.service'
import { canonicalJson, NonCanonicalJsonError } from '../../lib/federation/canonical-json'
import { parseHandle } from '../../lib/federation/handle'
import { ACCOUNT_DELETED_PATH } from '../../lib/federation/account-deletion'
import { handleAccountDeletedNotice } from '../../services/federation/account-deletion-notices.service'
import { logger } from '../../lib/logger'
import { federationRateLimit } from '../../middleware/rate-limit.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'

const app = new Elysia().use(i18nPlugin)

app.use(federationRateLimit)

/**
 * Server identity manifest
 * GET /.well-known/parchment-server
 * Published for peer servers to discover our identity key, supported protocol
 * versions, and capabilities.
 */
app.get(
  '/.well-known/parchment-server',
  () => buildServerManifest(getOurServerId()),
  {
    detail: {
      tags: ['Federation'],
      description:
        'Publish this server\'s identity key, supported protocol versions, and capabilities',
    },
  },
)

/**
 * Well-known endpoint for user discovery
 * GET /.well-known/user/:alias
 * Returns public identity info for cross-server resolution
 */
app.get(
  '/.well-known/user/:alias',
  async ({ params: { alias }, status, t }) => {
    const userInfo = await resolveLocalUser(alias)

    if (!userInfo) {
      return status(404, { message: t('errors.notFound.user') })
    }

    return userInfo
  },
  {
    params: t.Object({
      alias: t.String(),
    }),
    detail: {
      tags: ['Federation'],
      description: 'Resolve a user by their alias for federation purposes',
    },
  },
)

/**
 * Federation inbox endpoint
 * POST /federation/inbox
 * Receives signed messages from other servers. Verifies the sender server's
 * signature (S2S auth + replay protection) before delegating to the message
 * handler for the client-level signature check.
 */
app.post(
  '/federation/inbox',
  async ({ body, request, status, set }) => {
    let bodyJson: string
    try {
      bodyJson = canonicalJson(body)
    } catch (err) {
      if (!(err instanceof NonCanonicalJsonError)) throw err
      return status(400, { message: err.message })
    }
    let auth: Awaited<ReturnType<typeof verifyInboundRequest>>
    try {
      auth = await verifyInboundRequest({
        method: request.method,
        path: '/federation/inbox',
        bodyJson,
        headers: request.headers,
      })
      logger.debug(
        { sender: auth.senderServerId, protocolVersion: auth.protocolVersion },
        'Inbound federation request authenticated',
      )
    } catch (err) {
      logger.warn(
        { err: (err as Error).message },
        'Inbound federation request failed S2S auth',
      )
      return status(401, {
        message: 'Federation auth failed',
        supported_protocol_versions: getSupportedProtocolVersions(),
      })
    }

    const message = body as FederationMessage

    const senderDomain = parseHandle(message.from)?.domain.toLowerCase()
    if (senderDomain !== auth.senderServerId.toLowerCase()) {
      logger.warn(
        { sender: auth.senderServerId, from: message.from },
        'Federation message sender is not hosted by the sending server',
      )
      return status(401, { message: 'Sender is not hosted by this server' })
    }
    if (auth.nonce !== message.nonce) {
      return status(401, { message: 'Transport nonce must match message nonce' })
    }

    const result = await processFederationMessage(message)

    if (!result.success) {
      return status(400, {
        message: result.error || 'Failed to process message',
      })
    }

    set.status = 202
    return { success: true }
  },
  {
    body: t.Object({
      protocol_version: t.Number({ minimum: 2 }),
      message_type: t.String(),
      message_version: t.Number(),
      nonce: t.String({ maxLength: 64 }),
      from: t.String({ maxLength: 320 }),
      to: t.String({ maxLength: 320 }),
      timestamp: t.String({ maxLength: 40 }),
      signature: t.String({ maxLength: 256 }),
      payload: t.Record(t.String(), t.Unknown()),
    }),
    detail: {
      tags: ['Federation'],
      description:
        'Receive a v2 federation message from another server. The request must carry a valid server signature, the `from` handle must live on the sending server, and the transport nonce must equal the message nonce so each user-signed message is accepted once. A body that is not valid RFC 8785 canonical JSON (integer-like keys, non-finite numbers, lone surrogates) is rejected with 400.',
    },
  },
)

/**
 * Account deletion notice
 * POST /federation/account-deleted
 * A peer announces that one of its users deleted their account. Signed by the
 * peer server alone, since the user's keys are gone.
 */
app.post(
  ACCOUNT_DELETED_PATH,
  async ({ body, request, status, set }) => {
    let senderServerId: string
    try {
      ;({ senderServerId } = await verifyInboundRequest({
        method: request.method,
        path: ACCOUNT_DELETED_PATH,
        bodyJson: canonicalJson(body),
        headers: request.headers,
      }))
    } catch (err) {
      logger.warn({ err: (err as Error).message }, 'Account deletion notice failed S2S auth')
      return status(401, {
        message: 'Federation auth failed',
        supported_protocol_versions: getSupportedProtocolVersions(),
      })
    }

    const result = await handleAccountDeletedNotice(body.handle, senderServerId)
    if (result === 'not-hosted-by-sender') {
      logger.warn({ sender: senderServerId, handle: body.handle }, 'Account deletion notice for a foreign handle')
      return status(403, { message: 'Handle is not hosted by the sending server' })
    }

    set.status = 202
    return { success: true }
  },
  {
    body: t.Object({ handle: t.String({ maxLength: 320 }) }),
    response: {
      202: t.Object({ success: t.Boolean() }),
      401: t.Object({
        message: t.String(),
        supported_protocol_versions: t.Array(t.Number()),
      }),
      403: t.Object({ message: t.String() }),
    },
    detail: {
      tags: ['Federation'],
      summary: 'Receive an account deletion notice',
      description:
        "A peer server announces that `handle`, one of its own users, deleted their account. The request carries only the server signature (`X-Parchment-*` headers over the canonical JSON body); the handle's domain must equal the sending server's id, or the notice is refused with 403. On success every local friendship, invitation, share in either direction, location-sharing row, key pin, block and cached profile naming the handle is removed. Repeating a notice is harmless.",
    },
  },
)

export default app
