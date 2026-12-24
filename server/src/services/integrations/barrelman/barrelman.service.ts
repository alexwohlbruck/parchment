/**
 * Barrelman client.
 *
 * Barrelman is the geospatial engine behind transit, GBFS and isochrone data.
 * Every one of those controllers needs the same three things — resolve the
 * integration config, attach the API key server-side, and turn upstream
 * failures into clean JSON — so that lives here rather than being repeated per
 * module.
 *
 * This is not a tile proxy. Tiles go through `proxy.controller.ts`, which
 * exists so MapLibre sources (which can't attach our auth header) can still
 * reach third-party tile servers. These are ordinary authenticated data calls
 * that happen to be served by another service.
 */

import { integrationManager } from '..'
import { IntegrationId } from '../../../types/integration.types'
import { apiError, fromUpstreamError } from '../../../lib/api/api-error'

/** Upstream timeout for everything but isochrones. */
export const DEFAULT_BARRELMAN_TIMEOUT_MS = 10_000

export interface BarrelmanRequestOptions {
  /** Cache-Control on the response we return. Default 'no-cache'. */
  cacheControl?: string
  /** Upstream timeout. Default 10s. */
  timeoutMs?: number
  /**
   * Forward the upstream JSON error body instead of replacing it with a
   * generic message. Only for endpoints whose 4xx bodies say something the
   * client can act on — isochrone's validation messages name the offending
   * parameter and its limit, which is worth surfacing.
   */
  forwardErrorBody?: boolean
  /** Sent as a JSON POST body. */
  body?: unknown
}

/**
 * Where Barrelman lives, and the key to reach it with.
 *
 * Normally the integration record, configured through Settings. `BARRELMAN_HOST`
 * overrides it so a branch can be pointed at its own Barrelman without editing
 * the database an instance shares — a preview clones the integration config
 * along with everything else, so without this every preview inherits whichever
 * Barrelman the source instance was using.
 */
export function resolveBarrelmanConfig(): { host?: string; apiKey?: string } | undefined {
  const systemIntegration = integrationManager
    .getConfiguredIntegrations()
    .find((i) => i.integrationId === IntegrationId.BARRELMAN)

  const config = systemIntegration?.config as
    | { host?: string; apiKey?: string }
    | undefined

  const host = process.env.BARRELMAN_HOST
  if (!host) return config

  return {
    host,
    // A host override usually comes with its own key; fall back to the
    // configured one so pointing at a local instance needs one variable.
    apiKey: process.env.BARRELMAN_API_KEY || config?.apiKey,
  }
}

/**
 * Where 3D landmarks come from: Barrelman, unless `LANDMARKS_HOST` says
 * otherwise.
 *
 * Landmarks live in Barrelman for now, but they are the one data set expected
 * to move out to a service of their own — a repository that accepts models
 * from anyone. Resolving them separately is what lets that happen, or lets a
 * branch serve its own catalog, without the basemap moving with them.
 */
export function resolveLandmarksConfig(): { host?: string; apiKey?: string } | undefined {
  const host = process.env.LANDMARKS_HOST
  if (!host) return resolveBarrelmanConfig()
  return { host, apiKey: process.env.LANDMARKS_API_KEY || undefined }
}

/**
 * Call a Barrelman endpoint and return its JSON response.
 *
 * Handles integration config lookup, the auth header, error response wrapping
 * and the upstream timeout. The API key never reaches the client.
 */
export async function requestBarrelman(
  path: string,
  query: Record<string, unknown>,
  options: BarrelmanRequestOptions = {},
): Promise<Response> {
  const {
    cacheControl = 'no-cache',
    timeoutMs = DEFAULT_BARRELMAN_TIMEOUT_MS,
    forwardErrorBody = false,
    body,
  } = options

  const config = resolveBarrelmanConfig()
  if (!config?.host) {
    return new Response(JSON.stringify(apiError('Barrelman not configured')), {
      status: 501,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  const params = new URLSearchParams()
  for (const [k, v] of Object.entries(query)) {
    if (v != null && v !== '') params.set(k, String(v))
  }

  const headers: Record<string, string> = {}
  if (config.apiKey) {
    headers['Authorization'] = `Bearer ${config.apiKey}`
  }

  if (body !== undefined) headers['Content-Type'] = 'application/json'

  const response = await fetch(`${config.host}${path}?${params}`, {
    headers,
    signal: AbortSignal.timeout(timeoutMs),
    ...(body !== undefined && { method: 'POST', body: JSON.stringify(body) }),
  })

  if (!response.ok) {
    // Return a clean JSON error instead of forwarding upstream HTML. Opting
    // in to forwardErrorBody passes a JSON body straight through; anything
    // else upstream sends (an HTML error page, say) still gets replaced.
    const errorBody = forwardErrorBody ? await safeJson(response) : null
    return new Response(
      JSON.stringify(fromUpstreamError(errorBody, `Upstream error: ${response.status}`)),
      { status: response.status, headers: { 'Content-Type': 'application/json' } },
    )
  }

  return new Response(await response.arrayBuffer(), {
    status: 200,
    headers: {
      'Content-Type': 'application/json',
      'Cache-Control': cacheControl,
    },
  })
}

/** Parse a response body as JSON, or null when it isn't JSON at all. */
async function safeJson(response: Response): Promise<unknown | null> {
  try {
    const body = await response.json()
    return body && typeof body === 'object' ? body : null
  } catch {
    return null
  }
}

export class BarrelmanError extends Error {
  constructor(readonly status: number, path: string) {
    super(`Barrelman ${path} responded ${status}`)
  }
}

/** Send a JSON request to Barrelman with the service key, returning the parsed body (null for 204). */
export async function sendBarrelman<T>(
  method: 'GET' | 'PUT' | 'DELETE',
  path: string,
  body?: unknown,
  timeoutMs = DEFAULT_BARRELMAN_TIMEOUT_MS,
): Promise<T | null> {
  const config = resolveBarrelmanConfig()
  if (!config?.host) throw new BarrelmanError(501, path)
  const headers: Record<string, string> = {}
  if (config.apiKey) headers.Authorization = `Bearer ${config.apiKey}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const response = await fetch(`${config.host}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(timeoutMs),
  })
  if (!response.ok) throw new BarrelmanError(response.status, path)
  return response.status === 204 ? null : ((await response.json()) as T)
}
