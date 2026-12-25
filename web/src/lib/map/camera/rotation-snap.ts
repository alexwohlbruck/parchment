import { GridSnapMode } from '@/types/map.types'
import {
  GRID_SNAP_THRESHOLD_DEG,
  angularDistanceDeg,
  findGriddedCity,
  gridOrientations,
} from '@/lib/geo/grid-orientation'

interface RotationSnapSettings {
  center: { lng: number; lat: number } | null | undefined
  northUpSnap: boolean | undefined
  gridSnapMode: GridSnapMode | undefined
}

/** Bearings a rotation may snap to at `center`: true north and the local city's street grid. */
export function rotationSnapTargets({
  center,
  northUpSnap,
  gridSnapMode,
}: RotationSnapSettings): number[] {
  const targets: number[] = []

  // North-up snap (replaces the engine's native bearingSnap).
  if (northUpSnap !== false) {
    targets.push(0)
  }

  // City street-grid snap.
  const mode = gridSnapMode ?? GridSnapMode.NORTH_UP
  if (mode !== GridSnapMode.OFF) {
    const city = center
      ? findGriddedCity({ lng: center.lng, lat: center.lat })
      : null
    if (city) targets.push(...gridOrientations(city.bearing, mode))
  }

  return targets
}

/**
 * The bearing a settled rotation should snap to, or null to leave it alone:
 * whichever enabled target is closest, when it is within the threshold and not
 * already aligned.
 */
export function rotationSnapBearing({
  bearing: current,
  ...settings
}: RotationSnapSettings & {
  /** The bearing the rotation gesture settled on. */
  bearing: number
}): number | null {
  const targets = rotationSnapTargets(settings)
  if (targets.length === 0) return null

  // Snap to the nearest enabled target, if within threshold and not already
  // aligned (a redundant easeTo would needlessly re-fire rotate events).
  let best = targets[0]
  let bestDelta = Infinity
  for (const target of targets) {
    const delta = angularDistanceDeg(current, target)
    if (delta < bestDelta) {
      bestDelta = delta
      best = target
    }
  }

  if (bestDelta > GRID_SNAP_THRESHOLD_DEG || bestDelta < 0.1) return null

  return best
}
