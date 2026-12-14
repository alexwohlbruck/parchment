import type { LngLat } from '@/types/map.types'

/** MapLibre's world is 512 px wide at zoom 0; the app's zooms are all in that scale. */
const MAPLIBRE_TILE_SIZE = 512
const HALF_FOV_TANGENT = Math.tan(Math.PI / 8)
const DEG = Math.PI / 180

export const IMMERSIVE_GLOBE_RADIUS_SCALE = 0.14

/** The app's camera, in MapLibre's units: degrees, and MapLibre zoom. */
export interface ViewCamera {
  center: LngLat
  zoom: number
  bearing: number
  pitch: number
}

export interface Viewport {
  width: number
  height: number
}

/**
 * ImmersiveMap's world width in CSS pixels on the flat map. Its camera sits at
 * `1 - frac(zoom) / 2` over a world of `2^floor(zoom)`, seen through a π/4
 * field of view, so the scale depends on the viewport height and is not
 * exponential between whole zooms.
 */
function immersiveWorldSize(zoom: number, height: number, radiusScale: number): number {
  const whole = Math.floor(zoom)
  const distance = 1 - 0.5 * (zoom - whole)
  return (height * 2 * Math.PI * radiusScale * 2 ** whole) / (2 * distance * HALF_FOV_TANGENT)
}

export function maplibreZoomFromImmersive(
  zoom: number,
  height: number,
  radiusScale = IMMERSIVE_GLOBE_RADIUS_SCALE,
): number {
  return Math.log2(immersiveWorldSize(zoom, height, radiusScale) / MAPLIBRE_TILE_SIZE)
}

export function immersiveZoomFromMaplibre(
  zoom: number,
  height: number,
  radiusScale = IMMERSIVE_GLOBE_RADIUS_SCALE,
): number {
  const ratio = (MAPLIBRE_TILE_SIZE * 2 ** zoom * 2 * HALF_FOV_TANGENT) / (height * 2 * Math.PI * radiusScale)
  const whole = Math.floor(Math.log2(ratio))
  return whole + 2 * (1 - 2 ** whole / ratio)
}

function mercator(lngLat: LngLat, worldSize: number): { x: number; y: number } {
  const lat = Math.max(-85.051129, Math.min(85.051129, lngLat.lat)) * DEG
  return {
    x: ((lngLat.lng + 180) / 360) * worldSize,
    y: ((1 - Math.log(Math.tan(Math.PI / 4 + lat / 2)) / Math.PI) / 2) * worldSize,
  }
}

function lngLatOf(x: number, y: number, worldSize: number): LngLat {
  const lng = (x / worldSize) * 360 - 180
  const n = Math.PI * (1 - (2 * y) / worldSize)
  return { lng, lat: Math.atan(Math.sinh(n)) / DEG }
}

/** Distance from the camera to the point it looks at, in screen pixels. */
function focalLength(viewport: Viewport): number {
  return viewport.height / 2 / HALF_FOV_TANGENT
}

/** Where a coordinate lands on screen, on the flat map; null behind the camera. */
export function projectLngLat(lngLat: LngLat, camera: ViewCamera, viewport: Viewport): { x: number; y: number } | null {
  const worldSize = MAPLIBRE_TILE_SIZE * 2 ** camera.zoom
  const point = mercator(lngLat, worldSize)
  const center = mercator(camera.center, worldSize)
  const east = point.x - center.x
  const south = point.y - center.y
  const bearing = camera.bearing * DEG
  const right = east * Math.cos(bearing) + south * Math.sin(bearing)
  const down = -east * Math.sin(bearing) + south * Math.cos(bearing)

  const f = focalLength(viewport)
  const pitch = camera.pitch * DEG
  const depth = f - down * Math.sin(pitch)
  if (depth <= 0) return null
  return {
    x: viewport.width / 2 + (f * right) / depth,
    y: viewport.height / 2 + (f * down * Math.cos(pitch)) / depth,
  }
}

/** The ground coordinate under a screen point, on the flat map; null above the horizon. */
export function unprojectPoint(point: { x: number; y: number }, camera: ViewCamera, viewport: Viewport): LngLat | null {
  const f = focalLength(viewport)
  const pitch = camera.pitch * DEG
  const ax = point.x - viewport.width / 2
  const ay = point.y - viewport.height / 2
  const denominator = f * Math.cos(pitch) + ay * Math.sin(pitch)
  if (denominator <= 0) return null
  const down = (ay * f) / denominator
  const right = (ax * (f - down * Math.sin(pitch))) / f

  const bearing = camera.bearing * DEG
  const east = right * Math.cos(bearing) - down * Math.sin(bearing)
  const south = right * Math.sin(bearing) + down * Math.cos(bearing)
  const worldSize = MAPLIBRE_TILE_SIZE * 2 ** camera.zoom
  const center = mercator(camera.center, worldSize)
  return lngLatOf(center.x + east, center.y + south, worldSize)
}

/** The MapLibre zoom that fits bounds inside a viewport less its padding, seen from straight above. */
export function zoomToFit(
  bounds: { minLng: number; minLat: number; maxLng: number; maxLat: number },
  viewport: Viewport,
  padding: { top: number; bottom: number; left: number; right: number },
): number {
  const unit = mercator({ lng: bounds.maxLng, lat: bounds.minLat }, 1)
  const origin = mercator({ lng: bounds.minLng, lat: bounds.maxLat }, 1)
  const width = Math.max(viewport.width - padding.left - padding.right, 1)
  const height = Math.max(viewport.height - padding.top - padding.bottom, 1)
  const spanX = Math.max(unit.x - origin.x, 1e-12)
  const spanY = Math.max(unit.y - origin.y, 1e-12)
  return Math.log2(Math.min(width / spanX, height / spanY) / MAPLIBRE_TILE_SIZE)
}
