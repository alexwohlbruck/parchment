import type { LngLat } from '@/types/map.types'
import { clamp, toDeg, toRad } from '@/lib/math'
import { EARTH_RADIUS_M } from './earth'

/** Planar interpolation between two points, `t` clamped to [0, 1]. */
export function lerpLatLng(a: LngLat, b: LngLat, t: number): LngLat {
  const u = clamp(t, 0, 1)
  return {
    lat: a.lat + (b.lat - a.lat) * u,
    lng: a.lng + (b.lng - a.lng) * u,
  }
}

/** Walk `speed * seconds` metres from `origin` along a heading (0° north, 90° east), equirectangular. */
export function projectLatLng(
  origin: LngLat,
  speedMps: number,
  headingDeg: number,
  seconds: number,
): LngLat {
  const distanceM = speedMps * seconds
  const dLatM = distanceM * Math.cos(toRad(headingDeg))
  const dLngM = distanceM * Math.sin(toRad(headingDeg))
  // Convert meters → degrees. The lng-meter scale shrinks by cos(lat)
  // toward the poles; lat-meter scale is constant.
  const latRadians = toRad(origin.lat)
  const dLat = toDeg(dLatM / EARTH_RADIUS_M)
  const dLng = toDeg(dLngM / (EARTH_RADIUS_M * Math.cos(latRadians)))
  return { lat: origin.lat + dLat, lng: origin.lng + dLng }
}

/** Initial great-circle bearing from `a` to `b` in degrees (0 north, 90 east). */
export function bearingDeg(a: LngLat, b: LngLat): number {
  const lat1 = toRad(a.lat)
  const lat2 = toRad(b.lat)
  const dLng = toRad(b.lng - a.lng)
  const y = Math.sin(dLng) * Math.cos(lat2)
  const x =
    Math.cos(lat1) * Math.sin(lat2) -
    Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLng)
  const deg = (Math.atan2(y, x) * 180) / Math.PI
  return (deg + 360) % 360
}

/** Equirectangular distance in metres: cheap enough per frame, and not the same number as a haversine. */
export function distanceMeters(a: LngLat, b: LngLat): number {
  const x =
    (toRad(b.lng) - toRad(a.lng)) * Math.cos(toRad((a.lat + b.lat) / 2))
  const y = toRad(b.lat) - toRad(a.lat)
  return Math.sqrt(x * x + y * y) * EARTH_RADIUS_M
}
