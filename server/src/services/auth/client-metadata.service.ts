import axios from 'axios'
import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { oauthClients, type OAuthClient } from '../../schema/oauth.schema'
import { assertPublicUrl, outboundRequestConfig } from '../../lib/outbound-fetch'
import { MemoCache } from '../../lib/memo-cache'
import { ClientMetadataError, parseClientMetadata } from '../../lib/auth/client-metadata'
import { logger } from '../../lib/logger'

const MAX_DOCUMENT_BYTES = 5 * 1024
const FETCH_TIMEOUT_MS = 5000

const clients = new MemoCache<OAuthClient>({ max: 500, ttlMs: 60 * 60 * 1000 })

async function fetchDocument(clientId: string): Promise<unknown> {
  await assertPublicUrl(clientId)
  const response = await axios.get(clientId, {
    ...outboundRequestConfig,
    maxContentLength: MAX_DOCUMENT_BYTES,
    timeout: FETCH_TIMEOUT_MS,
    headers: { Accept: 'application/json' },
    responseType: 'json',
  })
  return response.data
}

/** Fetches and checks a client's metadata document, storing it as the client so codes and tokens can reference it. */
async function loadClient(clientId: string): Promise<OAuthClient> {
  const metadata = parseClientMetadata(clientId, await fetchDocument(clientId))
  const fields = {
    name: metadata.name,
    redirectUris: metadata.redirectUris,
    clientUri: metadata.clientUri ?? null,
  }
  const [client] = await db
    .insert(oauthClients)
    .values({ id: clientId, ...fields })
    .onConflictDoUpdate({ target: oauthClients.id, set: fields })
    .returning()
  return client
}

async function storedClient(clientId: string): Promise<OAuthClient | null> {
  const [client] = await db.select().from(oauthClients).where(eq(oauthClients.id, clientId))
  return client ?? null
}

/**
 * The client a metadata URL describes, re-fetched at most hourly. While its host is unreachable the last
 * accepted copy stands in, so connected apps keep refreshing; an invalid document is never used.
 */
export async function clientFromMetadataUrl(clientId: string): Promise<OAuthClient | null> {
  try {
    return await clients.get(clientId, () => loadClient(clientId))
  } catch (error) {
    logger.warn({ clientId, err: error }, 'Client metadata document unavailable')
    return error instanceof ClientMetadataError ? null : storedClient(clientId)
  }
}
