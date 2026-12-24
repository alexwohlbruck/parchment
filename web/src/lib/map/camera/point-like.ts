import type { LngLat } from '@/types/map.types'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'

export type PointLike = [number, number] | { x: number; y: number }

export function toPoint(point: PointLike) {
  return Array.isArray(point) ? { x: point[0], y: point[1] } : point
}

export function toLngLat(value: unknown): LngLat {
  const [lng, lat] = resolveMapCenter(value)
  return { lng, lat }
}

/** A coordinate with the `toArray` callers expect of MapLibre's `LngLat`. */
export function lngLatObject({ lng, lat }: LngLat) {
  return { lng, lat, toArray: () => [lng, lat] as [number, number] }
}

/** Bounds with the getters callers expect of MapLibre's `LngLatBounds`. */
export function boundsObject({ north, south, east, west }: { north: number; south: number; east: number; west: number }) {
  return {
    getNorth: () => north,
    getSouth: () => south,
    getEast: () => east,
    getWest: () => west,
    toArray: () => [[west, south], [east, north]],
  }
}
