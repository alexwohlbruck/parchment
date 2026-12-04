import type { RouteWaypoint } from '@/types/routes.types'

export interface RouteTurnaround {
  lat: number
  lng: number
  index: number
}

const REVERSAL_DEGREES = 150

function vec(p: RouteWaypoint, q: RouteWaypoint): [number, number] {
  const midLat = (((p.lat + q.lat) / 2) * Math.PI) / 180
  return [(q.lng - p.lng) * Math.cos(midLat), q.lat - p.lat]
}

function angle(u: [number, number], v: [number, number]): number {
  const mu = Math.hypot(u[0], u[1])
  const mv = Math.hypot(v[0], v[1])
  if (!mu || !mv) return 0
  const c = Math.max(-1, Math.min(1, (u[0] * v[0] + u[1] * v[1]) / (mu * mv)))
  return (Math.acos(c) * 180) / Math.PI
}

/** Waypoints where the route bends back on itself: the apex of an out-and-back. */
export function routeTurnarounds(w: RouteWaypoint[]): RouteTurnaround[] {
  const out: RouteTurnaround[] = []
  for (let i = 1; i < w.length - 1; i++) {
    if (angle(vec(w[i - 1], w[i]), vec(w[i], w[i + 1])) >= REVERSAL_DEGREES) {
      out.push({ lat: w[i].lat, lng: w[i].lng, index: i })
    }
  }
  return out
}
