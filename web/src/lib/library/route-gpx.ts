import { routeTrack } from '@/lib/data-export/export-geo'
import { toGpx } from '@/lib/geo-file/geo-write'
import type { RouteBody, RouteMode } from '@/types/routes.types'

/**
 * A route as GPX: its waypoints as a `<rte>`, for devices that navigate
 * point to point, and its full path as a `<trk>`, for those that follow lines.
 */
export function routeGpx(route: { name: string; description?: string; mode: RouteMode; body: RouteBody }): string {
  const track = routeTrack({ ...route, description: route.description ?? null })
  const points = route.body.waypoints.map(w => ({ position: [w.lng, w.lat], name: w.name }))
  return toGpx(
    { type: 'FeatureCollection', features: route.body.geometry.length > 1 ? [track] : [] },
    route.name,
    [{ name: route.name, points }],
  )
}
