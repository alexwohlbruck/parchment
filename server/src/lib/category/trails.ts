import type { Place } from '../../types/place.types'
import { metersBetween } from '../geo/distance'

export const TRAILS_GROUP_ID = 'group/trails'

export interface TrailSummary {
  /** Metres. */
  length: number
  /** Metres climbed, when the route says. */
  ascent: number | null
}

/** OSM's `distance` is kilometres unless a unit follows; `ascent` is metres. */
function parseMeasure(value: string | undefined, unit: 'km' | 'm'): number | null {
  const match = value?.trim().match(/^([\d.]+)\s*(km|mi|m|ft)?$/i)
  if (!match) return null
  const n = Number(match[1])
  if (!Number.isFinite(n)) return null
  const factor = { km: 1000, mi: 1609.344, m: 1, ft: 0.3048 }[(match[2]?.toLowerCase() ?? unit) as 'km' | 'mi' | 'm' | 'ft']
  return n * factor
}

function lineLength(nodes: { lat: number; lng: number }[] | undefined): number {
  let total = 0
  for (let i = 1; i < (nodes?.length ?? 0); i++) total += metersBetween(nodes![i - 1], nodes![i])
  return total
}

/** A trail's length and climb from its mapped line or its route tags; null for a trailhead or anything without either. */
export function trailSummary(place: Pick<Place, 'geometry' | 'tags'>): TrailSummary | null {
  const geometry = place.geometry?.value
  const mapped = geometry?.type === 'linestring' ? lineLength(geometry.nodes) : 0
  const length = mapped || parseMeasure(place.tags?.distance, 'km')
  if (!length) return null
  const ascent = parseMeasure(place.tags?.ascent, 'm')
  return { length: Math.round(length), ascent: ascent === null ? null : Math.round(ascent) }
}

/** Category results with `trail { value: { length, ascent } }` where a result is a trail. */
export function withTrailSummaries<P extends Pick<Place, 'geometry' | 'tags'>>(places: P[]): (P & { trail?: { value: TrailSummary } })[] {
  return places.map((place) => {
    const summary = trailSummary(place)
    return summary ? { ...place, trail: { value: summary } } : place
  })
}
