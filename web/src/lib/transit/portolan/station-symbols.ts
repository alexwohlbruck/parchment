// Which station, marker and bullet symbols are on the map, and what each one shows:
// the tiles' symbols narrowed to an isolated line or an itinerary, with the bullets
// of lines not running faded.

import { METERS_PER_DEGREE } from '@/lib/geo/earth'
import { distanceToLine } from '@/lib/geo/geo-line'
import { activeRouteIdx, bulletIdsOf, routesOf, stationServesRoute, stationVisible } from './expressions'
import type { PortolanTripLeg } from './portolan-transit.types'
import { bareRouteId } from './route-ref'

/** Route-level activity masks aren't published, so feature-level ones decide everywhere. */
const NO_MASKS: Record<string, string> = {}

/** A tile station further than this from every stop on a path is not on it: a platform-to-entrance offset, not the next station. */
export const PATH_MATCH_M = 160
/** A bullet rides the line between stops, so it is measured against the chain of them. */
export const LEG_PATH_M = 400

const METERS_PER_DEGREE_LAT = 110_540

export function nearAnyStop([lng, lat]: [number, number], stops: [number, number][]): boolean {
  const kx = METERS_PER_DEGREE * Math.cos((lat * Math.PI) / 180)
  for (const [plng, plat] of stops) {
    const dx = (lng - plng) * kx
    const dy = (lat - plat) * METERS_PER_DEGREE_LAT
    if (dx * dx + dy * dy <= PATH_MATCH_M * PATH_MATCH_M) return true
  }
  return false
}

/** Whether a symbol sits on the isolated route's running path; without a path, everything does. */
export function onPath(f: any, stops: [number, number][] | null): boolean {
  if (!stops) return true
  const [lng, lat] = f.geometry?.coordinates ?? []
  if (lng == null) return false
  return nearAnyStop([lng, lat], stops)
}

/**
 * The leg a symbol belongs to, and which of that leg's lines it is, or null.
 * Structure decides the line and the leg's own stop list decides the span.
 */
export function tripLegFor(f: any, legs: PortolanTripLeg[] | null): { routes: string[]; route: string } | null {
  const p = f?.properties
  if (!p || !legs) return null
  const [lng, lat] = f.geometry?.coordinates ?? []
  if (lng == null) return null
  const isCat = p.ftype === 'cat'
  for (const leg of legs) {
    const route = leg.routes.find(r => stationServesRoute(p, r, NO_MASKS, null))
    if (!route) continue
    const onLeg = isCat
      ? leg.stops.length > 1 && distanceToLine(leg.stops, [lng, lat]) <= LEG_PATH_M
      : nearAnyStop([lng, lat], leg.stops)
    if (onLeg) return { routes: leg.routes, route }
  }
  return null
}

/** Routes running per bare stop id, as departure boards report them. */
export type StopService = Map<string, Set<string>>

/** One answer from every publisher's boards; a route any of them saw running at a stop is running there. */
export function mergeStopService(bySource: Iterable<StopService>): StopService | null {
  const merged: StopService = new Map()
  for (const entries of bySource) {
    for (const [stopId, routes] of entries) {
      merged.set(stopId, new Set([...(merged.get(stopId) ?? []), ...routes]))
    }
  }
  return merged.size ? merged : null
}

export function stopServiceSignature(service: StopService | null): string {
  return service ? [...service].map(([k, v]) => `${k}:${[...v].sort().join('+')}`).sort().join(';') : ''
}

/** The routes a station's own ids say are running, or null when no board covering it has answered. */
export function serviceAt(service: StopService | null, props: any): Set<string> | null {
  if (!service) return null
  for (const raw of String(props?.gtfs_ids ?? '').split(';')) {
    if (!raw) continue
    // "f-dr5r-nyctsubway:250N": the feed's own id follows the onestop id.
    const running = service.get(raw.slice(raw.indexOf(':') + 1))
    if (running) return running
  }
  return null
}

const withBullets = (f: any, ids: string[]) => ({ ...f, properties: { ...f.properties, brow: 'row-' + ids.join('|') } })

/**
 * A station's bullets with the lines not running here faded, never dropped. A departure
 * board decides where one has been read; elsewhere the tiles' timetable masks at `at` do.
 */
export function serviceDimmedBullets(f: any, at: Date | null, service: StopService | null, classesOff: Set<string>): any {
  const p = f.properties
  const labeled = p.ftype === 'station' || (p.ftype === 'marker' && p.nmarkers > 1)
  if (!labeled) return f

  const running = serviceAt(service, p)
  if (running) {
    const routes = routesOf(p)
    const ids = bulletIdsOf(p, i => {
      const id = routes[i] ? bareRouteId(routes[i]) : ''
      return !!id && !running.has(id)
    })
    return ids.length ? withBullets(f, ids) : f
  }

  if (!at) return f
  const idx = activeRouteIdx(p, NO_MASKS, at, classesOff)
  if (!idx) return f
  const awake = new Set(idx)
  const ids = bulletIdsOf(p, i => !awake.has(i))
  return ids.length ? withBullets(f, ids) : f
}

/**
 * A surviving marker redrawn as one dot in the isolated route's own colour, on the
 * centreline. A marker whose route colour is unknown keeps its union image.
 */
export function isolatedMarkerFeature(f: any, routeId: string): any {
  const p = f.properties
  if (p.ftype !== 'marker') return f
  const i = routesOf(p).indexOf(routeId)
  if (i < 0) return f
  const hex = String(p.route_colors ?? '').split(',')[i]?.toUpperCase()
  if (!/^[0-9A-F]{6}$/.test(hex ?? '')) return f
  // `@0`: the isolated ribbon no longer rides its slot, so neither does its dot.
  return { ...f, properties: { ...p, icon: `dots-${hex}@0` } }
}

/** The identity a tile symbol is deduplicated by across cached zoom levels. */
export function symbolKey(sourceLayer: string, f: any, p: any): string {
  return sourceLayer === 'cat'
    ? `${f.geometry?.coordinates}|${p.route}|${p.band}|${p.label}|${p.vec}`
    : `${sourceLayer}|${f.geometry?.coordinates}|${p.name ?? ''}|${p.routes ?? ''}`
}

/** Decodes a bullet's anchor offsets, which tiles carry as JSON text; false when they can't be read. */
export function parseCatAnchors(p: any): boolean {
  try {
    if (typeof p.vec === 'string') p.vec = JSON.parse(p.vec)
    if (typeof p.veclo === 'string') p.veclo = JSON.parse(p.veclo)
    return true
  } catch {
    return false
  }
}

/** Whether a symbol draws a name of its own: every station, and a complex's markers. */
export function labelsItsOwnName(p: any): boolean {
  if (p?.ftype === 'cat') return false
  return p?.ftype !== 'marker' || p?.nmarkers > 1
}

/**
 * Fills in what the layers read but the tiles don't carry: a bullet's routes as aligned
 * lists, a marker's icon, and for anything that letters a name its bullet strip and wrap count.
 */
export function prepareSymbol(p: any, rows: (name: string) => number): void {
  if (p.ftype === 'cat') {
    p.routes = p.route
    p.modes = p.mode
    return
  }
  if (p.ftype === 'marker') {
    // Lines filling the whole bundle draw a pill across it; anything less, one dot per line.
    p.icon = p.dots ? `dots-${p.dots}` : `pill-${p.span_px || 0}`
    if (!(p.nmarkers > 1)) return
  }
  const ids = bulletIdsOf(p)
  if (ids.length) p.brow = 'row-' + ids.join('|')
  p.nrows = rows(String(p.name ?? ''))
}

export interface SymbolView {
  isolatedRoute: string | null
  /** Stops on the isolated route's running path, when the caller knows it. */
  isolatedStops: [number, number][] | null
  tripLegs: PortolanTripLeg[] | null
  /** A drawn route is on the map, which takes the tiles' own stations off it. */
  drawn: boolean
  serviceTime: Date | null
  classesOff: Set<string>
  stopService: StopService | null
  now: Date
}

/**
 * The tile symbols to show. An isolated line or an itinerary narrows them to its own
 * stops; the network view keeps every station and only fades bullets.
 */
export function shownSymbols(symbols: any[], view: SymbolView): any[] {
  const { isolatedRoute, isolatedStops, tripLegs, serviceTime, classesOff, stopService } = view
  const dimmed = (f: any, at: Date) => serviceDimmedBullets(f, at, stopService, classesOff)

  if (isolatedRoute) {
    const at = serviceTime ?? view.now
    // A running path answers "does it stop here now"; without one the timetable masks do.
    return symbols
      .filter(f =>
        isolatedStops
          ? stationServesRoute(f.properties, isolatedRoute, NO_MASKS, null) && onPath(f, isolatedStops)
          : stationServesRoute(f.properties, isolatedRoute, NO_MASKS, at),
      )
      .map(f => isolatedMarkerFeature(dimmed(f, at), isolatedRoute))
  }
  if (tripLegs) {
    const at = serviceTime ?? view.now
    const shown: any[] = []
    for (const f of symbols) {
      const hit = tripLegFor(f, tripLegs)
      if (hit) shown.push(isolatedMarkerFeature(dimmed(f, at), hit.route))
    }
    return shown
  }
  if (view.drawn) return []
  const visible =
    serviceTime || classesOff.size ? symbols.filter(f => stationVisible(f.properties, NO_MASKS, serviceTime, classesOff)) : symbols
  const at = serviceTime ?? view.now
  return visible.map(f => dimmed(f, at))
}
