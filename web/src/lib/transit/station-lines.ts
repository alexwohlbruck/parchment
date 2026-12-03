import type { TransitStopInfo } from '@/types/place.types'
import { orderBullets } from '@/lib/transit/transit-bullets'

export type StationRoute = NonNullable<TransitStopInfo['routes']>[number]

/** A line at this station, as the header draws it. */
export type StationLine = StationRoute & {
  /** False when the board shows no run of this line inside its window —
   *  the night-time half of a system, drawn dimmed rather than dropped. */
  inService: boolean
}

/** What the header needs about the board the lines came off. */
export interface StationLinesContext {
  /** Lets a bullet open its route detail; without it a bullet is inert. */
  feedId?: string
  /** Whether service could be judged at all — an empty board is not
   *  evidence that nothing runs. */
  known: boolean
}

/** What a board published about one station. */
export interface StationLinesEntry {
  routes: StationRoute[]
  running: Set<string>
  ctx: StationLinesContext
}

/** Bullet-order input: the glyphs portolan sorts by are the bullet's own —
 *  short name, long name if there is none. Not parchment's translated mode
 *  fallback ("Tram"), which would sort by the UI language. */
const bulletOf = (r: StationRoute) => ({
  label: r.shortName || r.longName || '',
  color: r.color,
  id: r.id,
})

/** The same split off a raw route list, for a view holding the board's own
 *  `transitInfo` rather than a place id. */
export function transferLinesOf(routes: StationRoute[] | undefined): StationLine[] {
  const published = (routes ?? []).filter(r => r.via === 'transfer')
  const walked = (routes ?? [])
    .filter(r => r.via === 'nearby')
    .sort((a, b) => (a.distanceM ?? Infinity) - (b.distanceM ?? Infinity))
  // Each group keeps portolan's bullet order within itself, so the ribbon
  // order on the map beside the panel still reads across.
  return [...orderBullets(published, bulletOf), ...orderBullets(walked, bulletOf)].map(r => ({
    ...r,
    inService: true,
  }))
}

/** The station's own lines in bullet order, each marked in or out of service. */
export function ownStationLines(entry: StationLinesEntry): StationLine[] {
  // Station lines only, named positively. `via !== 'transfer'` used to say
  // the same thing and stopped being true the moment a third kind existed:
  // it swept the bus stop across the street into the badge row under the
  // station's name. An older server sends no `via` at all, and everything it
  // sends is a station line.
  const own = entry.routes.filter(r => !r.via || r.via === 'station')
  return orderBullets(own, bulletOf).map(r => ({
    ...r,
    inService: !entry.ctx.known || entry.running.has(r.id),
  }))
}
