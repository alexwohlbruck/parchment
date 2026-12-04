import type { PlaceVisitHistoryRequest } from '../../types/location-history.types'

export interface DateRange {
  start: Date
  end: Date
}

/** The requested window, or which rule it breaks. */
export function parseHistoryRange(
  start: string,
  end: string,
): DateRange | 'unparseable' | 'not-ascending' {
  const range = { start: new Date(start), end: new Date(end) }
  if (Number.isNaN(range.start.getTime()) || Number.isNaN(range.end.getTime())) {
    return 'unparseable'
  }
  if (range.start.getTime() >= range.end.getTime()) return 'not-ascending'
  return range
}

/** The optional chart window; anything invalid is dropped rather than failing the request. */
export function parseStatsRange(start?: string, end?: string): DateRange | undefined {
  if (!start || !end) return undefined
  const range = parseHistoryRange(start, end)
  return typeof range === 'string' ? undefined : range
}

export interface PlaceVisitQuery {
  lat: string
  lng: string
  minLat?: string
  minLng?: string
  maxLat?: string
  maxLng?: string
  radius?: string
  recentLimit?: string
}

function parseBounds(query: PlaceVisitQuery): PlaceVisitHistoryRequest['bounds'] {
  if (!(query.minLat && query.minLng && query.maxLat && query.maxLng)) return undefined
  const minLat = Number.parseFloat(query.minLat)
  const minLng = Number.parseFloat(query.minLng)
  const maxLat = Number.parseFloat(query.maxLat)
  const maxLng = Number.parseFloat(query.maxLng)
  const valid =
    Number.isFinite(minLat) &&
    Number.isFinite(minLng) &&
    Number.isFinite(maxLat) &&
    Number.isFinite(maxLng) &&
    minLat <= maxLat &&
    minLng <= maxLng
  return valid ? { minLat, minLng, maxLat, maxLng } : undefined
}

/**
 * Null when the coordinate is not numeric. A partial or inverted bounds box, or a
 * non-numeric radius or limit, is left out instead.
 */
export function parsePlaceVisitQuery(query: PlaceVisitQuery): PlaceVisitHistoryRequest | null {
  const lat = Number.parseFloat(query.lat)
  const lng = Number.parseFloat(query.lng)
  if (!Number.isFinite(lat) || !Number.isFinite(lng)) return null

  const radius = query.radius ? Number.parseFloat(query.radius) : undefined
  const recentLimit = query.recentLimit
    ? Number.parseInt(query.recentLimit, 10)
    : undefined
  const bounds = parseBounds(query)

  return {
    lat,
    lng,
    ...(bounds ? { bounds } : {}),
    ...(radius !== undefined && Number.isFinite(radius) ? { radius } : {}),
    ...(recentLimit !== undefined && Number.isFinite(recentLimit) ? { recentLimit } : {}),
  }
}
