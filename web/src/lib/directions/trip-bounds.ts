import type { TripsResponse } from '@/types/directions.types'
import type { LatLngBounds } from '@/lib/geo/map-bounds'
import type { Rect } from '@/lib/map/camera/map-padding'

/**
 * Bounds of the visible trips' geometry plus the requested waypoints, which
 * can sit off the snapped route (a POI pinned beside the road).
 */
export function tripsBounds(
  trips: TripsResponse,
  visibleTripIds: Set<string>,
): LatLngBounds | null {
  const bounds = { minLat: Infinity, minLng: Infinity, maxLat: -Infinity, maxLng: -Infinity }
  const extend = (c: { lat?: unknown; lng?: unknown } | null | undefined) => {
    if (typeof c?.lat !== 'number' || typeof c.lng !== 'number') return
    if (Math.abs(c.lat) > 90 || Math.abs(c.lng) > 180) return
    bounds.minLat = Math.min(bounds.minLat, c.lat)
    bounds.maxLat = Math.max(bounds.maxLat, c.lat)
    bounds.minLng = Math.min(bounds.minLng, c.lng)
    bounds.maxLng = Math.max(bounds.maxLng, c.lng)
  }

  const visible = trips.trips.filter(trip => visibleTripIds.has(trip.id))
  if (visible.length === 0) return null

  for (const trip of visible) {
    for (const segment of trip.segments) {
      if (Array.isArray(segment.geometry)) segment.geometry.forEach(extend)
    }
  }
  trips.request?.waypoints?.forEach(wp => extend(wp?.coordinate))

  return Number.isFinite(bounds.minLat) ? bounds : null
}

/**
 * The view already frames a trip whose on-screen box is `box`: it sits inside the visible `view` and spans at least
 * `fill` of it one way or the other. Both are in screen pixels, so a pitched camera's horizon doesn't count as framing.
 */
export function boxFillsView(box: Rect, view: Rect, fill = 0.5): boolean {
  const inside =
    box.x >= view.x && box.y >= view.y && box.x + box.width <= view.x + view.width && box.y + box.height <= view.y + view.height
  if (!inside) return false
  const tall = box.height / (view.height || 1)
  const wide = box.width / (view.width || 1)
  return Math.max(tall, wide) >= fill
}
