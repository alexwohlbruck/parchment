import type { Map as MaplibreMap } from 'maplibre-gl'
import { routeTiles, tileUrl } from '@/lib/guidance/route-tiles'
import { pointAt, type MeasuredLine } from '@/lib/guidance/nav-route'
import type { ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import type { ResselPosition } from '@/types/ressel.types'

/** How far ahead of the traveller tiles are fetched, by how fast the mode covers ground; metres. */
const AHEAD_METERS: Record<string, number> = { driving: 8000, cycling: 3000, walking: 1200 }
/** The view shows about this far either side of the route. */
const REACH_METERS = 500
const MAX_TILES_PER_BURST = 150
const CONCURRENT = 6
/** Ressel keeps 300 tiles on a phone; more at a time would push out the nearest. */
const RESSEL_MAX_TILES = 200
const RESSEL_AHEAD_METERS: Record<string, number> = { ...AHEAD_METERS, driving: 4000 }
/** The tilted view shows far to the sides, so the widest strip that stays within the limit. */
const RESSEL_REACH_METERS = [1000, 750, 500, 250]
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

interface StretchFetcher {
  /** False when the map cannot fetch yet. */
  fetch(route: MeasuredLine, from: number, to: number): boolean
  stop(): void
}

/** Keeps a stretch of the road ahead fetched, topped up once the traveller is halfway through it. */
function keepAhead(aheadMeters: Record<string, number>, fetcher: StretchFetcher) {
  let coveredTo = -Infinity
  let coveredRoute: MeasuredLine | null = null
  return {
    update(route: MeasuredLine, s: number, mode: string) {
      const ahead = aheadMeters[mode] ?? aheadMeters.driving
      if (route !== coveredRoute) coveredTo = -Infinity
      if (s + ahead / 2 < coveredTo) return
      if (!navigator.onLine || saveData() || document.visibilityState === 'hidden') return
      if (!fetcher.fetch(route, Math.max(s, coveredTo), s + ahead)) return
      coveredRoute = route
      coveredTo = s + ahead
    },
    stop() {
      fetcher.stop()
      coveredTo = -Infinity
      coveredRoute = null
    },
  }
}

/**
 * Fetches the map tiles along the road ahead in one burst, so the cellular radio wakes once for a long stretch
 * instead of every time the view crosses a tile edge. The tiles land in the browser's and the service worker's
 * caches, where the map finds them.
 */
export function createRoutePrefetch(map: MaplibreMap) {
  const fetched = new Set<string>()
  let queue: string[] = []
  let running = 0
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

  return keepAhead(AHEAD_METERS, {
    fetch(route, from, to) {
      const zoom = Math.floor(map.getZoom())
      const urls: string[] = []
      for (const source of tileSources(map)) {
        if (zoom < source.minzoom) continue
        for (const tile of routeTiles(route, from, to, Math.min(zoom, source.maxzoom), REACH_METERS)) {
          const url = tileUrl(source.template, tile)
          if (!url || fetched.has(url)) continue
          fetched.add(url)
          urls.push(url)
        }
      }
      queue.push(...urls.slice(0, MAX_TILES_PER_BURST))
      for (const dropped of urls.slice(MAX_TILES_PER_BURST)) fetched.delete(dropped)
      pump()
      return true
    },
    stop() {
      abort.abort()
      abort = new AbortController()
      queue = []
      fetched.clear()
    },
  })
}

/** The route's own points between two distances along it, with both ends. */
function pathBetween(route: MeasuredLine, from: number, to: number): ResselPosition[] {
  const end = Math.min(to, route.length)
  const between = route.points.filter((_, i) => route.cumulative[i] > from && route.cumulative[i] < end)
  return [pointAt(route, from), ...between, pointAt(route, end)].map(({ lng, lat }) => ({ lon: lng, lat }))
}

/** The same on Ressel, which knows its own tiles and keeps them where it looks first. */
export function createResselRoutePrefetch(map: Pick<ResselMapFacade, 'engine' | 'getZoom'>) {
  let abort = new AbortController()
  let lastZoom = NaN
  return keepAhead(RESSEL_AHEAD_METERS, {
    fetch(route, from, to) {
      const { engine } = map
      const exact = map.getZoom()
      const settled = Math.abs(exact - lastZoom) < SETTLED_ZOOM_CHANGE
      lastZoom = exact
      if (!engine || !settled) return false
      if (from >= route.length || !engine.fetchTiles || !engine.tilesFor) return true
      const along = pathBetween(route, from, to)
      // Between two whole zooms it draws from the tiles of both.
      const zoom = Math.floor(exact)
      const strips = RESSEL_REACH_METERS.map(metres => ({
        area: { along, metres },
        zooms: [zoom, zoom + 1] as [number, number],
        limit: RESSEL_MAX_TILES,
      }))
      const strip = strips.find(options => engine.tilesFor!(options).total <= RESSEL_MAX_TILES) ?? strips.at(-1)!
      engine.fetchTiles(strip, { signal: abort.signal }).catch(() => {})
      return true
    },
    stop() {
      abort.abort()
      abort = new AbortController()
      lastZoom = NaN
    },
  })
}
