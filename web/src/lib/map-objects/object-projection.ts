import { MEAN_EARTH_CIRCUMFERENCE_M } from '@/lib/geo/earth'
import { type Placed } from '@/lib/map-objects/object.types'

/** Mercator units per CSS pixel at a given zoom — MapLibre's 512px tile grid. */
export const mercatorPerPixel = (zoom: number) => 1 / (512 * 2 ** zoom)

/**
 * Project one object, without allocating.
 *
 * The same numbers `MercatorCoordinate.fromLngLat` and
 * `meterInMercatorCoordinateUnits` produce, and `map-objects.test.ts` holds
 * them to that — this exists only to avoid the two objects and the round trip
 * back through `latFromMercatorY` that the pair costs per call. That is
 * nothing once, and a measurable share of a rebuild across a few thousand
 * trees, which is work done while somebody is panning.
 */
export function project(
  lng: number,
  lat: number,
  elevation: number,
  out: Pick<Placed, 'x' | 'y' | 'z' | 'perMetre'>,
) {
  const perMetre = 1 / (MEAN_EARTH_CIRCUMFERENCE_M * Math.cos((lat * Math.PI) / 180))
  out.x = (180 + lng) / 360
  out.y = (180 - (180 / Math.PI) * Math.log(Math.tan(Math.PI / 4 + (lat * Math.PI) / 360))) / 360
  out.z = elevation * perMetre
  out.perMetre = perMetre
}

/**
 * The ground under a long object as a plane through its ends: the height at its
 * anchor and the rise per unit run east and south, from `sample`, which reads
 * the terrain at an offset in metres east and south of the anchor.
 *
 * The anchor takes the ends' mean rather than its own height, so consecutive
 * spans meet at shared ends and a wire reaches both of its poles.
 */
export function groundPlane(
  heading: number,
  along: number,
  across: number,
  sample: (east: number, south: number) => number,
): { elevation: number; gx: number; gy: number } {
  const c = Math.cos(heading)
  const s = Math.sin(heading)
  const a = along / 2
  const start = sample(-c * a, -s * a)
  const end = sample(c * a, s * a)
  const rise = along > 0 ? (end - start) / along : 0
  if (!(across > 0)) return { elevation: (start + end) / 2, gx: rise * c, gy: rise * s }
  const b = across / 2
  const left = sample(s * b, -c * b)
  const right = sample(-s * b, c * b)
  const tilt = (right - left) / across
  return { elevation: (start + end + left + right) / 4, gx: rise * c - tilt * s, gy: rise * s + tilt * c }
}

/** Longitude and latitude of a mercator position. */
export function unproject(x: number, y: number): [number, number] {
  return [x * 360 - 180, (360 / Math.PI) * Math.atan(Math.exp((1 - 2 * y) * Math.PI)) - 90]
}
