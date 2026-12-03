import * as turf from '@turf/turf'

export function metersBetween(
  a: { lat: number; lng: number },
  b: { lat: number; lng: number },
): number {
  return turf.distance([a.lng, a.lat], [b.lng, b.lat], { units: 'meters' })
}
