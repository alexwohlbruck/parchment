import { isAllowedRedirectUri } from './redirect-uri'

const MAX_REDIRECT_URIS = 10
const SECRET_AUTH_METHODS = new Set(['client_secret_basic', 'client_secret_post', 'client_secret_jwt'])

/** The document was fetched but is not one we accept; unlike a fetch failure, never fall back to a stored copy. */
export class ClientMetadataError extends Error {}

export interface ClientMetadata {
  name: string
  redirectUris: string[]
  clientUri?: string
}

/** Whether a client_id names a Client ID Metadata Document rather than a registered client. */
export function isClientMetadataUrl(clientId: string): boolean {
  let url: URL
  try {
    url = new URL(clientId)
  } catch {
    return false
  }
  if (url.protocol !== 'https:' || url.username || url.password || url.hash) return false
  if (url.pathname === '/' || clientId.endsWith('#')) return false
  const rawPath = clientId.slice(url.origin.length).split(/[?#]/)[0]
  return !rawPath.split('/').some((segment) => segment === '.' || segment === '..')
}

/** Validates a fetched metadata document against the URL it came from, or throws with the reason. */
export function parseClientMetadata(clientId: string, document: unknown): ClientMetadata {
  if (!document || typeof document !== 'object' || Array.isArray(document)) {
    throw new ClientMetadataError('The client metadata document is not a JSON object')
  }
  const doc = document as Record<string, unknown>
  if (doc.client_id !== clientId) throw new ClientMetadataError('The client metadata document names a different client_id')
  if (doc.client_secret !== undefined || doc.client_secret_expires_at !== undefined) {
    throw new ClientMetadataError('A client metadata document must not carry a client secret')
  }
  if (typeof doc.token_endpoint_auth_method === 'string' && SECRET_AUTH_METHODS.has(doc.token_endpoint_auth_method)) {
    throw new ClientMetadataError('Clients identified by a metadata document must be public')
  }

  const redirectUris = doc.redirect_uris
  if (
    !Array.isArray(redirectUris) ||
    !redirectUris.length ||
    redirectUris.length > MAX_REDIRECT_URIS ||
    !redirectUris.every((uri): uri is string => typeof uri === 'string' && isAllowedRedirectUri(uri))
  ) {
    throw new ClientMetadataError(`The client metadata document needs 1 to ${MAX_REDIRECT_URIS} allowed redirect_uris`)
  }

  const host = new URL(clientId).host
  const name = typeof doc.client_name === 'string' ? doc.client_name.trim().slice(0, 100) : ''
  const clientUri = typeof doc.client_uri === 'string' && sameHost(doc.client_uri, host) ? doc.client_uri : undefined
  return { name: name || host, redirectUris, clientUri }
}

function sameHost(uri: string, host: string) {
  try {
    const url = new URL(uri)
    return url.protocol === 'https:' && url.host === host
  } catch {
    return false
  }
}
