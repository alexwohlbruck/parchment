/**
 * Shared access to the portolan tile proxy.
 *
 * The pyramid index is fetched once per session and shared: the renderer and
 * the station/route lookups all need it, and each keeping its own cache meant
 * opening the map and opening a station header both paid for it.
 */
import { api } from '@/lib/api'
import { OFFLINE_CACHE, offlineCacheKey } from '@/lib/offline/offline-cache'
import { MERGED_FEED, parseMergedTileJSON } from '@/lib/transit/portolan-merged'
import type {
  PortolanIndexEntry,
  PortolanMergedTileJSON,
  PortolanStyleSet,
} from '@/types/portolan.types'

export const proxyBase = () => `${api.defaults.baseURL}/proxy/portolan`

export const feedUrl = (feed: string, file: string) =>
  `${proxyBase()}/${encodeURIComponent(feed)}/${file}`

let regionsPromise: Promise<PortolanIndexEntry[]> | null = null

export function ensureRegions(): Promise<PortolanIndexEntry[]> {
  if (!regionsPromise) {
    regionsPromise = fetch(`${proxyBase()}/index.json`)
      .then(r => (r.ok ? r.json() : []))
      .then(list => (Array.isArray(list) ? list : []))
      .catch(() => [])
  }
  return regionsPromise
}

export interface PortolanMerged extends PortolanMergedTileJSON {
  style: PortolanStyleSet | null
}

let mergedPromise: Promise<PortolanMerged | null> | null = null

async function fetchMerged(): Promise<PortolanMerged | null> {
  const res = await fetch(feedUrl(MERGED_FEED, 'tiles.json'))
  const tiles = res.ok ? parseMergedTileJSON(await res.json().catch(() => null)) : null
  if (!tiles) return null
  const style = await fetch(feedUrl(MERGED_FEED, 'style.json'))
    .then(r => (r.ok ? r.json() : null))
    .catch(() => null)
  return { ...tiles, style: style && typeof style === 'object' ? style : null }
}

/**
 * The merged pyramid's manifest, or null when this barrelman has none. An
 * answer is kept for the session; a request that never reached the server
 * is not, so the next sync asks again.
 */
export function ensureMerged(): Promise<PortolanMerged | null> {
  if (!mergedPromise) {
    const pending: Promise<PortolanMerged | null> = fetchMerged().catch(() => {
      if (mergedPromise === pending) mergedPromise = null
      return null
    })
    mergedPromise = pending
  }
  return mergedPromise
}

/** Whether a saved region holds the merged manifest, i.e. can draw it offline. */
export async function isMergedSaved(): Promise<boolean> {
  if (typeof caches === 'undefined') return false
  try {
    const cache = await caches.open(OFFLINE_CACHE)
    return !!(await cache.match(offlineCacheKey(feedUrl(MERGED_FEED, 'tiles.json'))))
  } catch {
    return false
  }
}

/** Test seam — drops the cached index so a suite can re-stub the fetch. */
export function _resetRegionsForTest() {
  regionsPromise = null
  mergedPromise = null
}
