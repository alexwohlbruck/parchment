import { portolanTileCache, type CachedResponse } from '../../lib/tile-cache'
import { logError } from '../../lib/logger'
import { resolveBarrelmanConfig } from '../integrations/barrelman/barrelman.service'
import { PUBLIC_TILE_CORS } from './tile-proxy-response'

/** The body a cached 404 replays. Matching what the live path returns
 *  keeps a hit and a miss indistinguishable to the client. */
const MISSING_BODY = new TextEncoder().encode('Upstream error')
  .buffer as ArrayBuffer

/**
 * Turn a cached answer back into a response.
 *
 * The headers are rebuilt rather than stored: they are a pure function of
 * the path and the status, and a stored header set would be one more thing
 * that can go stale. `X-Cache` is there so a HIT is visible in a browser's
 * network panel without instrumenting anything.
 */
function cachedResponse(
  rest: string,
  hit: CachedResponse,
  state: 'HIT' | 'MISS',
): Response {
  if (hit.status === 204) {
    return new Response(null, {
      status: 204,
      headers: { ...PUBLIC_TILE_CORS, 'X-Cache': state },
    })
  }
  if (hit.status !== 200) {
    // BodyInit rejects a nullable Uint8Array; a non-200 always has a body
    return new Response(hit.body ?? null, {
      status: hit.status,
      headers: { ...PUBLIC_TILE_CORS, 'X-Cache': state },
    })
  }
  const isJson = rest.endsWith('.json')
  return new Response(hit.body ?? null, {
    headers: {
      ...PUBLIC_TILE_CORS,
      'Content-Type': isJson
        ? 'application/json'
        : hit.contentType || 'application/x-protobuf',
      // pyramids rebuild on Barrelman's import cadence, so tiles get a
      // moderate TTL while the JSON manifests stay revalidated
      'Cache-Control': isJson ? 'no-cache' : 'public, max-age=3600',
      'X-Cache': state,
    },
  })
}

/** Remember an answer, then serve it. Every exit from the portolan route
 *  goes through here, so what is cached and what is sent cannot drift. */
function store(rest: string, key: string, value: CachedResponse): Response {
  portolanTileCache.set(key, value)
  return cachedResponse(rest, value, 'MISS')
}

const VERSION = /^[\w.-]{1,32}$/

/** A merged pyramid's tiles carry `?v=<version>`, so a rebuild must miss the cache. */
const cacheKey = (rest: string, version?: string) =>
  version && VERSION.test(version) ? `${rest}?v=${version}` : rest

/**
 * A file from portolan's MVT pyramids, which Barrelman serves at
 * /tiles/portolan/*. tiles.json templates are made relative, so a client
 * resolving them against the proxy's URL lands back on the proxy.
 */
export async function proxyPortolanFile(
  rest: string,
  version?: string,
): Promise<Response> {
  const key = cacheKey(rest, version)
  // Served from memory when we have it. The cache holds the answer the
  // client would have got, misses included — see lib/tile-cache.ts for
  // why the empties matter more than the hits.
  const cached = portolanTileCache.get(key)
  if (cached) return cachedResponse(rest, cached, 'HIT')

  try {
    const config = resolveBarrelmanConfig()
    if (!config?.host) {
      return new Response('Barrelman not configured', { status: 501 })
    }
    const targetUrl = new URL(`/tiles/portolan/${rest}`, config.host)

    const headers: Record<string, string> = {}
    if (config.apiKey) headers['Authorization'] = `Bearer ${config.apiKey}`

    const response = await fetch(targetUrl.toString(), {
      headers,
      signal: AbortSignal.timeout(10_000),
    })

    // an empty tile is a valid answer inside a pyramid: the cutter only
    // writes tiles a feature touches
    if (response.status === 204) {
      return store(rest, key, { status: 204, body: null, contentType: null })
    }

    if (!response.ok) {
      // a missing index.json means portolan isn't deployed on this
      // Barrelman — the client treats 404 as "feature absent", so no log
      if (response.status !== 404) {
        logError(
          `Portolan tile proxy: ${response.status} ${response.statusText}`,
        )
      }
      // A 404 is a stable answer — this pyramid has no such file, and the
      // client asks again on every load (the bus-only feeds have no
      // routes.json at all). Anything else is a fault upstream and must
      // not be remembered.
      if (response.status === 404) {
        return store(rest, key, {
          status: 404,
          body: MISSING_BODY,
          contentType: 'text/plain',
        })
      }
      return new Response('Upstream error', { status: response.status })
    }

    if (rest.endsWith('tiles.json')) {
      const body = (await response.json()) as { tiles?: string[] }
      if (Array.isArray(body.tiles)) {
        // absolute templates pointing at Barrelman become relative to
        // the feed directory; relative ones already are
        body.tiles = body.tiles.map((t) =>
          t.replace(/^https?:\/\/[^/]+\/tiles\/portolan\/[^/]+\//, ''),
        )
      }
      return store(rest, key, {
        status: 200,
        body: new TextEncoder().encode(JSON.stringify(body))
          .buffer as ArrayBuffer,
        contentType: 'application/json',
      })
    }

    const data = await response.arrayBuffer()
    return store(rest, key, {
      status: 200,
      body: data,
      contentType: response.headers.get('content-type'),
    })
  } catch (error) {
    logError('Portolan tile proxy error', error, { rest })
    return new Response('Proxy error', { status: 500 })
  }
}
