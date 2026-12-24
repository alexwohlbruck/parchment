import { martinTileCache, type CachedResponse } from '../../lib/tile-cache'
import { logError } from '../../lib/logger'
import {
  acceptsGzip,
  etagMatches,
  tileEtag,
} from '../../lib/tiles/tile-negotiation'
import {
  resolveBarrelmanConfig,
  resolveLandmarksConfig,
} from '../integrations/barrelman/barrelman.service'
import { PUBLIC_TILE_CORS } from './tile-proxy-response'

/** The body a cached Martin miss replays, matching the live path so a hit and
 *  a miss are indistinguishable to the client. */
const MARTIN_MISSING_BODY = new TextEncoder().encode('Upstream error')
  .buffer as ArrayBuffer

/**
 * Turn a cached Martin answer back into a response. Headers are rebuilt rather
 * than stored — they are a pure function of the status and the caller.
 *
 * A 200 body is held gzipped (see the route below), so the common path is a
 * straight handoff; a caller that cannot read gzip pays an unzip, which in
 * practice is nothing, because every browser can.
 */
function martinResponse(
  hit: CachedResponse,
  state: 'HIT' | 'MISS' | 'BYPASS',
  gzipOk: boolean,
  ifNoneMatch?: string,
): Response {
  if (hit.status !== 200) {
    return new Response(hit.body ?? null, {
      status: hit.status,
      headers: { ...PUBLIC_TILE_CORS, 'X-Cache': state },
    })
  }

  const body = hit.body ?? null
  const headers: Record<string, string> = {
    ...PUBLIC_TILE_CORS,
    'Content-Type': hit.contentType || 'application/x-protobuf',
    // A day of freshness, then a week in which the edge may serve the stale
    // tile while it refreshes behind the request — tiles only change on an
    // import, so making one unlucky user wait out a full origin round trip for
    // a byte-identical tile buys nothing.
    'Cache-Control': 'public, max-age=86400, stale-while-revalidate=604800',
    Vary: 'Accept-Encoding',
    'X-Cache': state,
  }

  if (!body) return new Response(null, { headers })

  headers['ETag'] = tileEtag(body)
  if (etagMatches(ifNoneMatch, headers['ETag'])) {
    return new Response(null, { status: 304, headers })
  }

  if (gzipOk) {
    headers['Content-Encoding'] = 'gzip'
    return new Response(body, { headers })
  }

  // Detached copy of the view's own bytes: `BodyInit` wants an ArrayBuffer, and
  // the one behind a Bun.gunzipSync result may be larger than the view over it.
  const plain = Bun.gunzipSync(new Uint8Array(body))
  return new Response(
    plain.buffer.slice(
      plain.byteOffset,
      plain.byteOffset + plain.byteLength,
    ) as ArrayBuffer,
    { headers },
  )
}

/** One upstream fetch's outcome, shared by every caller that asked for the
 *  same tile while it was in flight. */
interface MartinFetch {
  tile: CachedResponse
  /** Barrelman marked it `no-store`: a tile it could only partly build. */
  noStore: boolean
}

/**
 * Upstream fetches in flight, by cache key. A map view asks for the same tile
 * from several places at once — the style's source, the 3D-buildings probe, a
 * second tab, every edge location filling its cache — and without this each
 * of them went to Barrelman for it.
 */
const martinInflight = new Map<string, Promise<MartinFetch>>()

/** Passes a Barrelman file on as it came, uncached here: the upstream's cache-control already fits each kind of answer. */
async function passThrough(
  service: string,
  path: string,
  config: { host?: string; apiKey?: string } | undefined,
  acceptEncoding?: string,
): Promise<Response> {
  if (!config?.host)
    return new Response(`${service} not configured`, { status: 501 })
  try {
    // Compressed as the upstream sent it, never unzipped here to be sent on plain: a model is a third the size gzipped.
    const response = await fetch(new URL(`/tiles/${path}`, config.host), {
      headers: {
        ...(config.apiKey ? { Authorization: `Bearer ${config.apiKey}` } : {}),
        'Accept-Encoding': acceptsGzip(acceptEncoding) ? 'gzip' : 'identity',
      },
      decompress: false,
    } as BunFetchRequestInit & { decompress: false })
    // A 204 is an empty tile.
    const headers: Record<string, string> = {
      ...PUBLIC_TILE_CORS,
      vary: 'accept-encoding',
    }
    for (const name of [
      'content-type',
      'cache-control',
      'content-length',
      'content-encoding',
    ])
      if (response.headers.has(name))
        headers[name] = response.headers.get(name)!
    if (!response.ok)
      logError(`${service} proxy: ${response.status} for ${path}`)
    return new Response(response.ok ? response.body : null, {
      status: response.status,
      headers,
    })
  } catch (error) {
    logError(`${service} proxy error`, error, { path })
    return new Response('Proxy error', { status: 502 })
  }
}

/** 3D landmark placements and models. They may live on another host than the tiles (see `resolveLandmarksConfig`). */
export const proxyLandmarks = (path: string, acceptEncoding?: string) =>
  passThrough('Landmarks', `landmarks/${path}`, resolveLandmarksConfig(), acceptEncoding)

/** Models of trees and street furniture: the name of the current pack, or the pack `file` names. */
export const proxyObjectModels = (file?: string, acceptEncoding?: string) =>
  passThrough(
    'Object models',
    file ? `objects/models/${file}` : 'objects/models',
    resolveBarrelmanConfig(),
    acceptEncoding,
  )

export async function proxyBridgeModel(
  file: string,
  acceptEncoding?: string,
): Promise<Response> {
  const config = resolveBarrelmanConfig()
  if (!config?.host)
    return new Response('Barrelman not configured', { status: 501 })
  try {
    const response = await fetch(
      new URL(`/tiles/bridges/models/${file}`, config.host),
      {
        headers: {
          ...(config.apiKey
            ? { Authorization: `Bearer ${config.apiKey}` }
            : {}),
          'Accept-Encoding': acceptsGzip(acceptEncoding) ? 'gzip' : 'identity',
        },
        decompress: false,
      } as BunFetchRequestInit & { decompress: false },
    )
    return new Response(response.ok ? response.body : null, {
      status: response.status,
      headers: {
        'content-type': 'application/octet-stream',
        vary: 'accept-encoding',
        'cache-control': response.ok
          ? 'public, max-age=31536000, immutable'
          : 'no-store',
        ...(response.ok && response.headers.get('content-encoding') === 'gzip'
          ? { 'content-encoding': 'gzip' }
          : {}),
      },
    })
  } catch {
    return new Response('Proxy error', { status: 502 })
  }
}

/** Barrelman's basemap TileJSON reduced to its zoom range; its tile URLs are never passed on. */
export async function proxyBasemapZoomRange(): Promise<Response> {
  const config = resolveBarrelmanConfig()
  if (!config?.host)
    return new Response('Barrelman not configured', { status: 501 })
  try {
    const response = await fetch(new URL('/tiles/basemap.json', config.host), {
      headers: config.apiKey ? { Authorization: `Bearer ${config.apiKey}` } : {},
    })
    // A Barrelman without TileJSON answers 404, which the map reads as z14.
    if (!response.ok)
      return new Response(null, {
        status: response.status,
        headers: { 'cache-control': 'no-store' },
      })
    const { minzoom, maxzoom } = (await response.json()) as {
      minzoom?: number
      maxzoom?: number
    }
    return new Response(JSON.stringify({ tilejson: '3.0.0', minzoom, maxzoom }), {
      headers: {
        'content-type': 'application/json',
        'cache-control': 'public, max-age=300',
      },
    })
  } catch (error) {
    logError('Basemap TileJSON proxy error', error)
    return new Response('Proxy error', { status: 502 })
  }
}

export async function proxyBridgeIndex(
  tile: { z: string; x: string; y: string },
  requestHeaders: { ifNoneMatch?: string; acceptEncoding?: string },
): Promise<Response> {
  const { z, x, y } = tile
  const config = resolveBarrelmanConfig()
  if (!config?.host)
    return new Response('Barrelman not configured', { status: 501 })
  try {
    const response = await fetch(
      new URL(`/tiles/bridges/index/${z}/${x}/${y}`, config.host),
      {
        headers: {
          ...(config.apiKey
            ? { Authorization: `Bearer ${config.apiKey}` }
            : {}),
          ...(requestHeaders.ifNoneMatch
            ? { 'If-None-Match': requestHeaders.ifNoneMatch }
            : {}),
          'Accept-Encoding': acceptsGzip(requestHeaders.acceptEncoding)
            ? 'gzip'
            : 'identity',
        },
        decompress: false,
      } as BunFetchRequestInit & { decompress: false },
    )
    const passed = ['etag', 'cache-control', 'content-encoding'].flatMap(
      (name) => {
        const value = response.headers.get(name)
        return value ? [[name, value] as [string, string]] : []
      },
    )
    return new Response(response.ok ? response.body : null, {
      status: response.status,
      headers: {
        'content-type': 'application/json',
        vary: 'accept-encoding',
        ...(response.ok || response.status === 304
          ? Object.fromEntries(passed)
          : { 'cache-control': 'no-store' }),
      },
    })
  } catch {
    return new Response('Proxy error', { status: 502 })
  }
}

/**
 * Fetch one tile from Barrelman and remember it if it is cacheable. Runs once
 * per tile however many callers are waiting on it; see `martinInflight`.
 */
async function fetchMartinTile(
  tileUrl: URL,
  apiKey: string | undefined,
  cacheKey: string,
): Promise<MartinFetch> {
  const headers: Record<string, string> = {}
  if (apiKey) headers['Authorization'] = `Bearer ${apiKey}`

  // Only gzip or nothing: an upstream that could also answer br or zstd
  // would hand us an encoding the cache and the response do not handle.
  headers['Accept-Encoding'] = 'gzip'

  // `decompress: false` keeps Barrelman's gzip exactly as it arrived. By
  // default Bun's fetch unzips the body — while still reporting
  // `content-encoding: gzip` — so the tile would have to be zipped all
  // over again to be sent on. See the comment where it is stored.
  // Bun honours `decompress` at runtime; bun-types does not declare it.
  const init: BunFetchRequestInit & { decompress: false } = {
    headers,
    decompress: false,
  }
  const response = await fetch(tileUrl.toString(), init)

  if (!response.ok) {
    logError(`Barrelman tile proxy: ${response.status} ${response.statusText}`)
    const miss: CachedResponse = {
      status: response.status,
      body: MARTIN_MISSING_BODY,
      contentType: null,
    }
    // A 404 is a stable answer and worth remembering; a 5xx is the
    // upstream having a bad moment, and caching it for an hour would turn
    // a blip into an outage.
    if (response.status === 404) martinTileCache.set(cacheKey, miss)
    return { tile: miss, noStore: response.status !== 404 }
  }

  // Kept gzipped as Barrelman sent it: re-zipping a dense tile costs ~10 ms of
  // synchronous CPU, and the cache holds more tiles compressed.
  // Judged by the gzip magic number, never the header: a fetch that
  // unzipped anyway still reports `content-encoding: gzip`, and trusting
  // it would label plain bytes as gzip and hand every client a corrupt
  // tile. An MVT itself opens with 0x1a, so the two cannot be confused.
  const body = new Uint8Array(await response.arrayBuffer())
  const gzipped =
    body[0] === 0x1f && body[1] === 0x8b ? body : Bun.gzipSync(body)

  const tile: CachedResponse = {
    status: 200,
    body: gzipped.buffer.slice(
      gzipped.byteOffset,
      gzipped.byteOffset + gzipped.byteLength,
    ) as ArrayBuffer,
    contentType:
      response.headers.get('content-type') || 'application/x-protobuf',
  }
  // A tile Barrelman could only partly build (some of its decks unreadable) is passed on uncached.
  if (/no-store/.test(response.headers.get('cache-control') ?? '')) {
    return { tile, noStore: true }
  }
  martinTileCache.set(cacheKey, tile)
  return { tile, noStore: false }
}

/** Barrelman fronts Martin at /tiles/{source}/{z}/{x}/{y}; `decks` adds the 3D bridge decks drawn over a detail tile. */
export async function proxyMartinTile(
  params: { source: string; z: string; x: string; y: string },
  options: { decks: boolean; acceptEncoding?: string; ifNoneMatch?: string },
): Promise<Response> {
  const gzipOk = acceptsGzip(options.acceptEncoding)
  const ifNoneMatch = options.ifNoneMatch
  const { source, z, x, y } = params
  const decks = options.decks ? '?decks=1' : ''
  const cacheKey = `${source}/${z}/${x}/${y}${decks}`
  const hit = martinTileCache.get(cacheKey)
  if (hit) return martinResponse(hit, 'HIT', gzipOk, ifNoneMatch)

  try {
    const config = resolveBarrelmanConfig()
    // Kept as an escape hatch for a Martin reachable directly, which is what
    // a local Barrelman checkout serves behind its own /tiles route.
    const host = config?.host || process.env.MARTIN_HOST
    if (!host) {
      return new Response('Barrelman not configured', { status: 501 })
    }

    let pending = martinInflight.get(cacheKey)
    if (!pending) {
      const tileUrl = new URL(`/tiles/${source}/${z}/${x}/${y}${decks}`, host)
      pending = fetchMartinTile(tileUrl, config?.apiKey, cacheKey).finally(() =>
        martinInflight.delete(cacheKey),
      )
      martinInflight.set(cacheKey, pending)
    }
    const { tile, noStore } = await pending

    if (noStore) {
      const sent = martinResponse(tile, 'BYPASS', gzipOk)
      sent.headers.set('Cache-Control', 'no-store')
      return sent
    }
    return martinResponse(tile, 'MISS', gzipOk, ifNoneMatch)
  } catch (error) {
    logError('Barrelman tile proxy error', error, { params })
    return new Response('Proxy error', { status: 500 })
  }
}
