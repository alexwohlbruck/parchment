/**
 * Lines as vector tiles hand them over: cut at every tile edge, each piece
 * running a little way into its neighbours' buffer and ending wherever the cut
 * fell rather than at a vertex of the line.
 */

/** On the sphere the layer projects onto, so a span ends where its segment does. */
import { MEAN_EARTH_CIRCUMFERENCE_M } from '@/lib/geo/earth'

const METRES_PER_DEGREE = MEAN_EARTH_CIRCUMFERENCE_M / 360

export type Bounds = { minLng: number; maxLng: number; minLat: number; maxLat: number }

export function tileBounds(feature: any): Bounds | null {
  const { _x: x, _y: y, _z: z } = feature
  if (typeof x !== 'number' || typeof y !== 'number' || typeof z !== 'number') return null
  const n = 2 ** z
  const lat = (t: number) => (Math.atan(Math.sinh(Math.PI * (1 - (2 * t) / n))) * 180) / Math.PI
  return { minLng: (x / n) * 360 - 180, maxLng: ((x + 1) / n) * 360 - 180, minLat: lat(y + 1), maxLat: lat(y) }
}

export const inside = (b: Bounds | null, lng: number, lat: number) =>
  !b || (lng >= b.minLng && lng < b.maxLng && lat >= b.minLat && lat < b.maxLat)

/** Compass bearing and length in metres from a to b, flat-earth over a segment. */
export function measure(a: number[], b: number[]): { bearing: number; length: number } {
  const k = Math.cos((((a[1] + b[1]) / 2) * Math.PI) / 180)
  const east = (b[0] - a[0]) * k * METRES_PER_DEGREE
  const north = (b[1] - a[1]) * METRES_PER_DEGREE
  return { bearing: ((Math.atan2(east, north) * 180) / Math.PI + 360) % 360, length: Math.hypot(east, north) }
}

/** The bearing halfway between two, the way a tower turns to hold a bend. */
export function between(b1: number, b2: number): number {
  const r = (d: number) => (d * Math.PI) / 180
  return ((Math.atan2(Math.sin(r(b1)) + Math.sin(r(b2)), Math.cos(r(b1)) + Math.cos(r(b2))) * 180) / Math.PI + 360) % 360
}

export function linesOf(geometry: any): number[][][] {
  switch (geometry?.type) {
    case 'LineString': return [geometry.coordinates]
    case 'MultiLineString': return geometry.coordinates
    case 'Polygon': return geometry.coordinates
    case 'MultiPolygon': return geometry.coordinates.flat()
    default: return []
  }
}
