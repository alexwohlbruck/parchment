import type { Map as MaplibreMap } from 'maplibre-gl'
import { routeTiles, tileUrl } from '@/lib/guidance/route-tiles'
import type { MeasuredLine } from '@/lib/guidance/nav-route'

/** How far ahead of the traveller tiles are fetched, by how fast the mode covers ground; metres. */
const AHEAD_METERS: Record<string, number> = { driving: 8000, cycling: 3000, walking: 1200 }
/** The view shows about this far either side of the route. */
const REACH_METERS = 500
const MAX_TILES_PER_BURST = 150
const CONCURRENT = 6
/** A camera still flying in to the traveller changes its zoom by more between two positions. */
const SETTLED_ZOOM_CHANGE = 0.05

interface TileSource {
  template: string
  minzoom: number
  maxzoom: number
}

/** The xyz tile sources the style draws from. */
function tileSources(map: MaplibreMap): TileSource[] {
  const ids = new Set<string>()
  for (const id of map.getLayersOrder()) {
    const source = map.getLayer(id)?.source
    if (source) ids.add(source)
  }
  const sources: TileSource[] = []
  for (const id of ids) {
    const source = map.getSource(id) as { type?: string; tiles?: string[]; minzoom?: number; maxzoom?: number; scheme?: string } | undefined
    if (!source?.tiles?.[0] || source.scheme === 'tms') continue
    if (source.type !== 'vector' && source.type !== 'raster' && source.type !== 'raster-dem') continue
    sources.push({ template: source.tiles[0], minzoom: source.minzoom ?? 0, maxzoom: source.maxzoom ?? 22 })
  }
  return sources
}

const saveData = () => !!(navigator as Navigator & { connection?: { saveData?: boolean } }).connection?.saveData

/**
 * Fetches the map tiles along the road ahead in one burst, so the cellular radio wakes once for a long stretch
 * instead of every time the view crosses a tile edge. The tiles land in the browser's and the service worker's
 * caches, where the map finds them.
 */
export function createRoutePrefetch(map: MaplibreMap) {
  const fetched = new Set<string>()
  let queue: string[] = []
  let running = 0
  let coveredTo = -Infinity
  let coveredRoute: MeasuredLine | null = null
  let lastZoom = NaN
  let abort = new AbortController()

  function pump() {
    while (running < CONCURRENT && queue.length) {
      const url = queue.shift()!
      running++
      fetch(url, { signal: abort.signal, priority: 'low' } as RequestInit)
        .catch(() => fetched.delete(url))
        .finally(() => {
          running--
          pump()
        })
    }
  }

  return {
    /** Tops the fetched stretch up once the traveller is halfway through it and the camera has found its zoom. */
    update(route: MeasuredLine, s: number, mode: string) {
      const ahead = AHEAD_METERS[mode] ?? AHEAD_METERS.driving
      if (route !== coveredRoute) coveredTo = -Infinity
      if (s + ahead / 2 < coveredTo) return
      if (!navigator.onLine || saveData() || document.visibilityState === 'hidden') return
      const exactZoom = map.getZoom()
      const settled = Math.abs(exactZoom - lastZoom) < SETTLED_ZOOM_CHANGE
      lastZoom = exactZoom
      if (!settled) return
      const from = Math.max(s, coveredTo)
      coveredRoute = route
      coveredTo = s + ahead
      const zoom = Math.floor(exactZoom)
      const urls: string[] = []
      for (const source of tileSources(map)) {
        if (zoom < source.minzoom) continue
        for (const tile of routeTiles(route, from, coveredTo, Math.min(zoom, source.maxzoom), REACH_METERS)) {
          const url = tileUrl(source.template, tile)
          if (!url || fetched.has(url)) continue
          fetched.add(url)
          urls.push(url)
        }
      }
      queue.push(...urls.slice(0, MAX_TILES_PER_BURST))
      for (const dropped of urls.slice(MAX_TILES_PER_BURST)) fetched.delete(dropped)
      pump()
    },
    stop() {
      abort.abort()
      abort = new AbortController()
      queue = []
      fetched.clear()
      coveredTo = -Infinity
      coveredRoute = null
      lastZoom = NaN
    },
  }
}
