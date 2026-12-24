import { LocateFlySpeed, MapEngine, type LngLat, type MapBounds, type MapCamera } from '@/types/map.types'

export function resolveMapCenter(center: unknown): [number, number] {
  if (Array.isArray(center)) return [center[0], center[1]]
  const point = center as { lng?: number; lon?: number; lat?: number } | null
  if (point?.lng != null) return [point.lng, point.lat ?? 0]
  if (point?.lon != null) return [point.lon, point.lat ?? 0]
  return [0, 0]
}

export interface CameraReadout {
  coordinates: string
  zoom: string
  pitch: string
  bearing: string
}

export function formatCameraReadout(camera: MapCamera): CameraReadout {
  const [lng, lat] = resolveMapCenter(camera.center)
  return {
    coordinates: `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
    zoom: camera.zoom.toFixed(2),
    pitch: `${camera.pitch.toFixed(1)}°`,
    bearing: `${camera.bearing.toFixed(1)}°`,
  }
}

export function formatCameraReadoutText(camera: MapCamera): string {
  const { coordinates, zoom, pitch, bearing } = formatCameraReadout(camera)
  return `${coordinates} · z ${zoom} · pitch ${pitch} · bearing ${bearing}`
}

/** The box around a set of points, as when the corners of a screen rect are unprojected on a rotated map. */
export function boundsOfPoints(points: LngLat[]): MapBounds {
  const lats = points.map(p => p.lat)
  const lngs = points.map(p => p.lng)
  return {
    north: Math.max(...lats),
    south: Math.min(...lats),
    east: Math.max(...lngs),
    west: Math.min(...lngs),
  }
}

const TILT_EPSILON_DEG = 0.5

/** Rotated or pitched enough to offer the compass. */
export function isRotatedOrPitched(bearing: number, pitch: number): boolean {
  return Math.abs(bearing) > TILT_EPSILON_DEG || Math.abs(pitch) > TILT_EPSILON_DEG
}

const ZOOM_EPSILON = 0.01

export function zoomChanged(previous: number | null, zoom: number): boolean {
  return previous !== null && Math.abs(zoom - previous) > ZOOM_EPSILON
}

const LOCATE_ZOOM = 16

/** Flight time per setting: null jumps, undefined lets the engine pace the flight by distance. */
const LOCATE_FLY_MS: Record<LocateFlySpeed, number | null | undefined> = {
  [LocateFlySpeed.INSTANT]: null,
  [LocateFlySpeed.FAST]: 500,
  [LocateFlySpeed.NORMAL]: 1500,
  [LocateFlySpeed.SLOW]: undefined,
}

/** How the camera goes to the user's location: a jump when `fly` is false, else a flight. */
export function locateMove(speed: LocateFlySpeed, at: LngLat): { fly: boolean; camera: { center: [number, number]; zoom: number; duration?: number } } {
  const camera = { center: [at.lng, at.lat] as [number, number], zoom: LOCATE_ZOOM }
  const duration = Object.prototype.hasOwnProperty.call(LOCATE_FLY_MS, speed) ? LOCATE_FLY_MS[speed] : LOCATE_FLY_MS[LocateFlySpeed.NORMAL]
  if (duration === null) return { fly: false, camera }
  return { fly: true, camera: duration === undefined ? camera : { ...camera, duration } }
}

/** The engine to run: Mapbox only for those allowed it, the experimental ones only where they can run, MapLibre otherwise. */
export function resolveMapEngine(
  requested: MapEngine,
  canUseMapbox: boolean,
  canUseImmersive: boolean,
  canUseRessel: boolean,
): MapEngine {
  if (requested === MapEngine.MAPBOX && !canUseMapbox) return MapEngine.MAPLIBRE
  if (requested === MapEngine.IMMERSIVE && !canUseImmersive) return MapEngine.MAPLIBRE
  if (requested === MapEngine.RESSEL && !canUseRessel) return MapEngine.MAPLIBRE
  return requested
}
