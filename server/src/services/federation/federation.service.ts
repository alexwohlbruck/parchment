/**
 * Federation Service
 *
 * Core federation infrastructure for cross-server communication.
 * Handles user resolution, message sending, and signature verification.
 *
 * Business logic for specific message types is delegated to domain services:
 * - Friend invitations → friends.service
 * - Location updates → location-e2ee.service
 * - Resource sharing → sharing.service
 */

import axios from 'axios'
import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { verifySignature, MalformedSignatureInputError } from '../../lib/federation/signature'
import { parseHandle } from '../../lib/federation/handle'
import {
  buildClientSignableV2,
  canonicalJsonStringify,
  isTimestampFresh,
} from '../../lib/federation/canonical-message'
import {
  resolvePeerServer,
  signOutboundRequest,
} from './federation-auth.service'
import { origins } from '../../config'
import { logger } from '../../lib/logger'
import { assertPublicUrl, outboundRequestConfig } from '../../lib/outbound-fetch'

// ============================================================================
// Types
// ============================================================================

export type FederationMessageType =
  | 'FRIEND_INVITE'
  | 'FRIEND_ACCEPT'
  | 'FRIEND_REJECT'
  | 'LOCATION_UPDATE'
  | 'LOCATION_REQUEST'
  | 'RESOURCE_SHARE'
  | 'RELATIONSHIP_REVOKE'
  | 'REALTIME_EVENT'

/**
 * v2 federation message envelope. Every field except `signature` is covered
 * by the sending user's Ed25519 signature (see buildClientSignableV2).
 */
export interface FederationMessage {
  protocol_version: number
  message_type: FederationMessageType
  message_version: number
  nonce: string
  timestamp: string
  from: string
  to: string
  signature: string
  payload: Record<string, unknown>
}

export interface RemoteUserInfo {
  handle: string
  signingKey: string
  encryptionKey: string
  inbox: string
  name?: string
  picture?: string
}

// ============================================================================
// Server Identity
// ============================================================================

export function getServerDomain(): string {
  if (!origins.serverOrigin) {
    throw new Error('SERVER_ORIGIN environment variable is not set')
  }
  return origins.serverHostname
}

export function buildHandle(alias: string): string {
  return `${alias}@${getServerDomain()}`
}

export function isLocalHandle(handle: string): boolean {
  const parsed = parseHandle(handle)
  if (!parsed) return false
  return parsed.domain === getServerDomain()
}

// ============================================================================
// User Resolution
// ============================================================================

export async function resolveHandle(
  handle: string,
): Promise<RemoteUserInfo | null> {
  const parsed = parseHandle(handle)
  if (!parsed) return null

  if (isLocalHandle(handle)) {
    return resolveLocalUser(parsed.alias)
  } else {
    return resolveRemoteUser(parsed.alias, parsed.domain)
  }
}

export async function resolveLocalUser(
  alias: string,
): Promise<RemoteUserInfo | null> {
  const user = await db
    .select({
      alias: users.alias,
      signingKey: users.signingKey,
      encryptionKey: users.encryptionKey,
      firstName: users.firstName,
      lastName: users.lastName,
      picture: users.picture,
    })
    .from(users)
    .where(eq(users.alias, alias))
    .limit(1)

  if (!user[0] || !user[0].alias || !user[0].signingKey) {
    return null
  }

  const serverOrigin = origins.serverOrigin

  const nameParts = [user[0].firstName, user[0].lastName].filter(Boolean)
  const displayName = nameParts.length > 0 ? nameParts.join(' ') : undefined

  return {
    handle: buildHandle(user[0].alias),
    signingKey: user[0].signingKey,
    encryptionKey: user[0].encryptionKey || '',
    inbox: `${serverOrigin}/federation/inbox`,
    name: displayName,
    picture: user[0].picture || undefined,
  }
}

/**
 * Resolve a remote user via .well-known endpoint. Enforces HTTPS and triggers
 * a peer-server manifest resolve so the peer's identity key gets pinned (or
 * verified against an existing pin) before we trust anything it says.
 */
export async function resolveRemoteUser(
  alias: string,
  domain: string,
): Promise<RemoteUserInfo | null> {
  enforceHttpsDomain(domain)

  try {
    await resolvePeerServer(domain)
  } catch (err) {
    logger.warn(
      { domain, err: (err as Error).message },
      'Peer server manifest check failed; refusing to resolve remote user',
    )
    return null
  }

  try {
    const scheme = isLocalDevDomain(domain) ? 'http' : 'https'
    const url = `${scheme}://${domain}/.well-known/user/${encodeURIComponent(alias)}`
    await assertPublicUrl(url)
    const response = await axios.get<RemoteUserInfo>(url, {
      ...outboundRequestConfig,
      timeout: 10000,
      headers: {
        Accept: 'application/json',
        'User-Agent': `Parchment Federation/${
          process.env.npm_package_version || '1.0.0'
        }`,
      },
    })

    const expected = `${alias}@${domain}`.toLowerCase()
    if (
      response.status === 200 &&
      response.data &&
      response.data.handle?.toLowerCase() === expected
    ) {
      return response.data
    }
    return null
  } catch (error) {
    logger.error(
      { err: error, alias, domain },
      'Failed to resolve remote user',
    )
    return null
  }
}

// ============================================================================
// Message Transport
// ============================================================================

/**
 * Send a federation message to the home server of `targetHandle`. The message
 * is forwarded exactly as the client signed it, wrapped in a server-level
 * signature for S2S authentication.
 */
export async function sendFederationMessage(
  targetHandle: string,
  message: FederationMessage,
): Promise<boolean> {
  try {
    if (!message.nonce || !message.timestamp) {
      logger.error({ targetHandle }, 'Federation message missing nonce or timestamp')
      return false
    }

    const target = parseHandle(targetHandle)
    if (!target) {
      logger.error({ targetHandle }, 'Invalid federation target handle')
      return false
    }

    const userInfo = await resolveHandle(targetHandle)
    if (!userInfo) {
      logger.error({ targetHandle }, 'Failed to resolve handle for federation send')
      return false
    }
    const inboxUrl = userInfo.inbox
    const inboxHost = new URL(inboxUrl).host
    if (inboxHost.toLowerCase() !== target.domain.toLowerCase()) {
      logger.error(
        { targetHandle, inboxHost },
        'Refusing to send federation message to an inbox off the handle domain',
      )
      return false
    }
    if (inboxUrl.startsWith('http://') && !isLocalDevDomain(inboxHost)) {
      logger.error({ inboxUrl }, 'Refusing to send federation message over HTTP')
      return false
    }

    let peer
    try {
      peer = await resolvePeerServer(inboxHost)
    } catch (err) {
      logger.error(
        { inboxHost, err: (err as Error).message },
        'Peer server manifest check failed; aborting federation send',
      )
      return false
    }

    // Canonicalize the body for transport. Both sender and receiver hash the
    // canonical form, so JSON key-ordering differences between hosts can't
    // break signature verification.
    const bodyJson = canonicalJsonStringify(message)
    const url = new URL(inboxUrl)

    const serverAuthHeaders = await signOutboundRequest({
      method: 'POST',
      path: url.pathname,
      bodyJson,
      peerServerId: peer.serverId,
      nonce: message.nonce,
      timestamp: message.timestamp,
    })

    await assertPublicUrl(inboxUrl)
    const response = await axios.post(inboxUrl, bodyJson, {
      ...outboundRequestConfig,
      timeout: 15000,
      headers: {
        'Content-Type': 'application/json',
        'User-Agent': `Parchment Federation/${
          process.env.npm_package_version || '1.0.0'
        }`,
        ...serverAuthHeaders,
      },
    })

    return response.status === 202 || response.status === 200
  } catch (error) {
    logger.error(
      { err: error, targetHandle },
      'Failed to send federation message',
    )
    return false
  }
}

// ============================================================================
// Message Processing
// ============================================================================

/**
 * Process an incoming federation message.
 *
 * S2S authentication (server signature + replay check) is handled by the
 * inbox controller BEFORE this function is called. Here we verify the
 * client-level (user) signature and dispatch to the appropriate domain
 * service. REALTIME_EVENT carries no user signature: the server signature,
 * bound to the sender's domain by the inbox, is its only authentication.
 */
export async function processFederationMessage(
  message: FederationMessage,
): Promise<{ success: boolean; error?: string }> {
  const messageType = message.message_type
  const serverAttested = messageType === 'REALTIME_EVENT'
  if (
    !messageType ||
    !message.from ||
    !message.to ||
    (!message.signature && !serverAttested) ||
    !message.nonce ||
    !(message.protocol_version >= 2)
  ) {
    return { success: false, error: 'Invalid message structure' }
  }

  if (!isLocalHandle(message.to)) {
    return { success: false, error: 'Recipient is not on this server' }
  }

  if (!isTimestampFresh(message.timestamp, 300)) {
    return { success: false, error: 'Message timestamp outside acceptable skew' }
  }

  const sender = await resolveHandle(message.from)
  if (!sender) {
    return { success: false, error: 'Could not resolve sender' }
  }

  const payload = message.payload ?? {}
  if (!serverAttested) {
    const signatureError = verifyClientSignature(message, payload, sender.signingKey)
    if (signatureError) return { success: false, error: signatureError }
  }

  const parsed = parseHandle(message.to)
  if (!parsed) {
    return { success: false, error: 'Invalid recipient handle' }
  }

  const pick = (k: string): unknown => payload[k]

  switch (messageType) {
    case 'FRIEND_INVITE': {
      const { handleIncomingFriendInvite } = await import('../friends/friends.service')
      return handleIncomingFriendInvite(
        message.from,
        message.to,
        sender,
        message.signature,
      )
    }
    case 'FRIEND_ACCEPT': {
      const { handleIncomingFriendAccept } = await import('../friends/friends.service')
      return handleIncomingFriendAccept(message.from, message.to, sender)
    }
    case 'FRIEND_REJECT': {
      const { handleIncomingFriendReject } = await import('../friends/friends.service')
      return handleIncomingFriendReject(message.from, message.to)
    }
    case 'RELATIONSHIP_REVOKE': {
      const { handleIncomingRelationshipRevoke } = await import(
        '../friends/friends.service'
      )
      return handleIncomingRelationshipRevoke(message.from, message.to)
    }
    case 'LOCATION_UPDATE':
      return {
        success: false,
        error: 'Cross-server location updates are not supported',
      }
    case 'LOCATION_REQUEST': {
      const { handleIncomingLocationRequest } = await import(
        '../location/location-e2ee.service'
      )
      return handleIncomingLocationRequest(message.from, parsed.alias)
    }
    case 'RESOURCE_SHARE': {
      const encryptedData = pick('encryptedData') as string | undefined
      const nonce = pick('nonce') as string | undefined
      const resourceType = pick('resourceType') as string | undefined
      const resourceId = pick('resourceId') as string | undefined
      const role = pick('role') as string | undefined
      if (!encryptedData || !nonce || !resourceType || !resourceId) {
        return { success: false, error: 'Missing resource data' }
      }
      const { handleIncomingResourceShare } = await import('../sharing/sharing.service')
      return handleIncomingResourceShare(
        message.from,
        parsed.alias,
        resourceType,
        resourceId,
        encryptedData,
        nonce,
        message.signature,
        role === 'editor' ? 'editor' : 'viewer',
      )
    }
    case 'REALTIME_EVENT': {
      const eventType = pick('eventType') as string | undefined
      const eventPayload = pick('eventPayload')
      const recipientAliases = pick('recipientAliases') as
        | string[]
        | undefined
      if (!eventType || !Array.isArray(recipientAliases)) {
        return { success: false, error: 'Missing realtime event fields' }
      }
      const { handleIncomingRealtimeEvent } = await import(
        '../realtime/federation-inbound'
      )
      return handleIncomingRealtimeEvent(
        message.from,
        eventType,
        eventPayload,
        recipientAliases,
      )
    }
    default:
      return {
        success: false,
        error: `Unsupported message type: ${messageType}`,
      }
  }
}

function verifyClientSignature(
  message: FederationMessage,
  payload: Record<string, unknown>,
  signingKey: string,
): string | null {
  const signableMessage = buildClientSignableV2({
    protocol_version: message.protocol_version,
    message_type: message.message_type,
    message_version: message.message_version ?? 1,
    from: message.from,
    to: message.to,
    nonce: message.nonce,
    timestamp: message.timestamp,
    payload,
  })
  try {
    return verifySignature(signableMessage, message.signature, signingKey)
      ? null
      : 'Invalid signature'
  } catch (err) {
    if (err instanceof MalformedSignatureInputError) {
      return `Malformed signature input: ${(err as Error).message}`
    }
    throw err
  }
}

function enforceHttpsDomain(domain: string): void {
  if (isLocalDevDomain(domain)) return
  if (domain.startsWith('http://')) {
    throw new Error('Federation requires HTTPS peers')
  }
}

function isLocalDevDomain(domain: string): boolean {
  if (process.env.NODE_ENV === 'production') return false
  const host = domain.replace(/:\d+$/, '').toLowerCase()
  return host === 'localhost' || host === '127.0.0.1' || host === '::1'
}

