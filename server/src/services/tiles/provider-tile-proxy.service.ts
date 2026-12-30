import { integrationManager } from '../integrations'
import { ESRI_TILE_HOST } from '../integrations/esri/esri-integration'
import { GOOGLE_3D_TILES } from '../integrations/core/upstream-budget'
import { envApiKey } from '../integrations/core/env-integrations'
import { IntegrationId } from '../../types/integration.types'
import { logError } from '../../lib/logger'
import { overBudget } from './tile-proxy-response'

/** Fetches a vector tile from a provider whose key or token the integration holds. */
export async function proxyTileRequest(
  integrationId: IntegrationId,
  targetUrlFn: (apiKey: string, params: any) => string,
  params: any,
  errorContext: string,
): Promise<Response> {
  try {
    const systemIntegration = integrationManager
      .getConfiguredIntegrations()
      .find((i) => i.integrationId === integrationId)

    if (
      !systemIntegration ||
      (!systemIntegration.config?.apiKey &&
        !systemIntegration.config?.accessToken)
    ) {
      return new Response(`${integrationId} not configured`, { status: 501 })
    }

    const spent = overBudget(integrationId)
    if (spent) return spent

    const apiKey =
      systemIntegration.config.apiKey || systemIntegration.config.accessToken
    const targetUrl = targetUrlFn(apiKey, params)

    const response = await fetch(targetUrl)

    if (!response.ok) {
      logError(`${errorContext}: ${response.status} ${response.statusText}`)
      return new Response('Upstream error', { status: response.status })
    }

    const data = await response.arrayBuffer()

    return new Response(data, {
      headers: {
        'Content-Type': 'application/x-protobuf',
        'Cache-Control': 'public, max-age=3600',
      },
    })
  } catch (error) {
    logError(`${errorContext} proxy error`, error, { params })
    return new Response('Proxy error', { status: 500 })
  }
}

/** Esri services the proxy will fetch, by the name used in our tile URLs. */
const ESRI_SERVICES: Record<string, string> = {
  'world-imagery': 'World_Imagery',
}

export const isEsriService = (service: string) => service in ESRI_SERVICES

export async function proxyEsriTile(params: {
  service: string
  z: string
  y: string
  x: string
}): Promise<Response> {
  const { service, z, y, x } = params
  const upstream = ESRI_SERVICES[service]
  const apiKey = integrationManager
    .getConfiguredIntegrations()
    .find((i) => i.integrationId === IntegrationId.ESRI)?.config?.apiKey
  if (!apiKey) return new Response('esri not configured', { status: 501 })
  const spent = overBudget(IntegrationId.ESRI)
  if (spent) return spent

  try {
    const response = await fetch(
      `${ESRI_TILE_HOST}/${upstream}/MapServer/tile/${z}/${y}/${x}?token=${encodeURIComponent(apiKey)}`,
    )
    const contentType = response.headers.get('content-type') ?? ''
    // Esri answers a bad key or a missing tile with 200 and a JSON error.
    if (!response.ok || !contentType.startsWith('image/')) {
      if (response.ok)
        logError(`Esri ${upstream}: ${(await response.text()).slice(0, 200)}`)
      return new Response('Upstream error', {
        status: response.ok ? 502 : response.status,
      })
    }
    return new Response(await response.arrayBuffer(), {
      headers: {
        'Content-Type': contentType,
        'Cache-Control': 'public, max-age=86400, stale-while-revalidate=604800',
      },
    })
  } catch (error) {
    logError('Esri proxy error', error, { params })
    return new Response('Proxy error', { status: 500 })
  }
}

/** Upstream headers passed on; Google requires clients to honour its caching ones. */
const GOOGLE_3D_HEADERS = [
  'content-type',
  'cache-control',
  'etag',
  'expires',
  'last-modified',
]

/** `query` is the caller's own, whose placeholder key is replaced with the real one. */
export async function proxyGoogle3dTile(
  path: string,
  query: URLSearchParams,
  ifNoneMatch: string | null,
): Promise<Response> {
  const apiKey =
    integrationManager
      .getConfiguredIntegrations()
      .find((i) => i.integrationId === IntegrationId.GOOGLE_MAPS)?.config
      ?.apiKey ?? envApiKey(IntegrationId.GOOGLE_MAPS)
  if (!apiKey)
    return new Response('google-maps not configured', { status: 501 })
  // 429, not 503: the mesh renderer stops on it until the style reloads, but retries a 503.
  const spent = overBudget(GOOGLE_3D_TILES, 429)
  if (spent) return spent

  query.set('key', apiKey)

  try {
    const response = await fetch(
      `https://tile.googleapis.com/v1/3dtiles/${path}?${query}`,
      {
        headers: ifNoneMatch ? { 'If-None-Match': ifNoneMatch } : undefined,
      },
    )
    const headers = new Headers()
    for (const name of GOOGLE_3D_HEADERS) {
      const value = response.headers.get(name)
      if (value) headers.set(name, value)
    }
    if (!response.ok && response.status !== 304) {
      logError(`Google 3D tiles: ${response.status} ${response.statusText}`)
    }
    return new Response(response.body, { status: response.status, headers })
  } catch (error) {
    logError('Google 3D tiles proxy error', error)
    return new Response('Proxy error', { status: 500 })
  }
}

export async function proxyLoomTile(params: {
  service: string
  z: string
  x: string
  y: string
}): Promise<Response> {
  const { service, z, x, y } = params
  try {
    const targetUrl = `https://loom.cs.uni-freiburg.de/tiles/${service}/geo/${z}/${x}/${y}.mvt`
    const response = await fetch(targetUrl)

    if (!response.ok) {
      throw new Error(
        `Failed to fetch from Loom: ${response.status} ${response.statusText}`,
      )
    }

    const data = await response.arrayBuffer()

    return new Response(data, {
      headers: {
        'Content-Type': 'application/x-protobuf',
        'Cache-Control': 'public, max-age=86400',
      },
    })
  } catch (error) {
    logError('Proxy error', error)
    return new Response('Proxy error', { status: 500 })
  }
}
