import { distance } from '@turf/turf'
import { GRIDDED_CITIES, type GriddedCity } from '@/lib/geo/gridded-cities'
import { GridSnapMode } from '@/types/map.types'

/**
 * Degrees within which a rotation gesture snaps to a grid-aligned bearing.
 * Matches Mapbox GL's default `bearingSnap` (7°) used for north-up snapping,
 * so grid snapping feels identical to the native north snap.
 */
export const GRID_SNAP_THRESHOLD_DEG = 7

/** Normalize an angle to the [0, 360) range. */
function normalizeBearing(deg: number): number {
  return ((deg % 360) + 360) % 360
}

/** Smallest absolute angle between two bearings, in [0, 180]. */
export function angularDistanceDeg(a: number, b: number): number {
  const diff = normalizeBearing(a - b)
  return diff > 180 ? 360 - diff : diff
}

/**
 * The gridded city whose activation radius currently contains `center`, or
 * null if none do. When radii overlap, the nearest city center wins.
 */
export function findGriddedCity(center: {
  lng: number
  lat: number
}): GriddedCity | null {
  let best: GriddedCity | null = null
  let bestDist = Infinity
  for (const city of GRIDDED_CITIES) {
    const d = distance([center.lng, center.lat], [city.center.lng, city.center.lat], { units: 'kilometers' })
    if (d <= city.radiusKm && d < bestDist) {
      best = city
      bestDist = d
    }
  }
  return best
}

/**
 * The grid-aligned bearings worth snapping to, given the snap mode:
 * - NORTH_UP: just the grid's upright orientation (its primary axis folded to
 *   the bearing nearest north).
 * - ALL: all four 90°-rotated orientations of the grid.
 */
export function gridOrientations(
  gridBearing: number,
  mode: GridSnapMode,
): number[] {
  if (mode === GridSnapMode.OFF) return []
  const base = normalizeBearing(gridBearing) % 90 // primary axis folded into 0–90°
  const all = [0, 1, 2, 3].map(k => normalizeBearing(base + k * 90))
  if (mode === GridSnapMode.ALL) return all
  // NORTH_UP: keep only the orientation(s) no more than 45° from north — i.e.
  // the most-upright one (e.g. NYC 29° → 29°, a 70° grid → 340°). At the exact
  // 45° tie (e.g. Boston's 315°≡45° grid) both near-north orientations qualify,
  // so a release at either one still snaps.
  return all.filter(o => angularDistanceDeg(o, 0) <= 45 + 1e-9)
}
