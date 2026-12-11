/**
 * Color mappings for route surface, incline, and bike-friendliness profiles.
 * Shared between the elevation chart and the map route visualization.
 *
 * Each profile is driven by a single GraphHopper path-detail field:
 *   - surface:  `surface` encoded value
 *   - incline:  `average_slope` encoded value
 *   - stress:   Barrelman's bike suitability score, else `bike_priority` (cycling only)
 *   - infrastructure: Barrelman's bike facility for the way (cycling only)
 */

import type { TravelMode } from '@/types/directions.types'
import { bikeSuitabilityColor } from '@server/lib/directions/bike-suitability'

export type RouteProfileType =
  | 'surface'
  | 'incline'
  | 'stress'
  | 'infrastructure'

export interface ProfileCategory {
  labelKey: string
  color: string
  caseColor: string // darker variant for map outline / case layer
  group: string
}

/** Metadata for each profile tab */
export interface ProfileTabDef {
  id: RouteProfileType
  labelKey: string
  /** Which travel modes show this tab */
  modes: TravelMode[]
}

/**
 * Ordered list of profile tabs. The UI renders only tabs whose `modes`
 * include the current travel mode.
 */
export const PROFILE_TABS: ProfileTabDef[] = [
  { id: 'stress', labelKey: 'directions.colorBy.profiles.stress', modes: ['cycling'] as TravelMode[] },
  { id: 'infrastructure', labelKey: 'directions.colorBy.profiles.infrastructure', modes: ['cycling'] as TravelMode[] },
  { id: 'surface', labelKey: 'directions.colorBy.profiles.surface', modes: ['cycling', 'walking', 'driving'] as TravelMode[] },
  { id: 'incline', labelKey: 'directions.colorBy.profiles.incline', modes: ['cycling', 'walking'] as TravelMode[] },
]

export const SURFACE_CATEGORIES: Record<string, ProfileCategory> = {
  paved_smooth: { labelKey: 'directions.colorBy.surface.paved', color: '#7ca06a', caseColor: '#426330', group: 'paved' },
  paved: { labelKey: 'directions.colorBy.surface.paved', color: '#7ca06a', caseColor: '#426330', group: 'paved' },
  paved_rough: { labelKey: 'directions.colorBy.surface.roughPaved', color: '#e97f00', caseColor: '#a54100', group: 'rough' },
  compacted: { labelKey: 'directions.colorBy.surface.compacted', color: '#e97f00', caseColor: '#a54100', group: 'rough' },
  gravel: { labelKey: 'directions.colorBy.surface.gravel', color: '#f86f3b', caseColor: '#b12b00', group: 'unpaved' },
  dirt: { labelKey: 'directions.colorBy.surface.dirt', color: '#f86f3b', caseColor: '#b12b00', group: 'unpaved' },
  path: { labelKey: 'directions.colorBy.surface.path', color: '#b33c2c', caseColor: '#761408', group: 'trail' },
  impassable: { labelKey: 'directions.colorBy.surface.impassable', color: '#b33c2c', caseColor: '#761408', group: 'trail' },
  unknown: { labelKey: 'directions.colorBy.unknown', color: '#c1a57b', caseColor: '#a18559', group: 'unknown' },
}

export const INCLINE_CATEGORIES: Record<string, ProfileCategory> = {
  steep_up:     { labelKey: 'directions.colorBy.incline.steepUp', color: '#b33c2c', caseColor: '#761408', group: 'steep_up' },
  moderate_up:  { labelKey: 'directions.colorBy.incline.up', color: '#f86f3b', caseColor: '#b12b00', group: 'moderate_up' },
  gentle_up:    { labelKey: 'directions.colorBy.incline.gentleUp', color: '#e97f00', caseColor: '#a54100', group: 'gentle_up' },
  flat:         { labelKey: 'directions.colorBy.incline.flat', color: '#a3c095', caseColor: '#7ca06a', group: 'flat' },
  gentle_down:  { labelKey: 'directions.colorBy.incline.gentleDown', color: '#7ca06a', caseColor: '#426330', group: 'gentle_down' },
  moderate_down:{ labelKey: 'directions.colorBy.incline.down', color: '#426330', caseColor: '#314d21', group: 'moderate_down' },
  steep_down:   { labelKey: 'directions.colorBy.incline.steepDown', color: '#314d21', caseColor: '#223815', group: 'steep_down' },
  unknown:      { labelKey: 'directions.colorBy.unknown', color: '#c1a57b', caseColor: '#a18559', group: 'unknown' },
}

// Coloured from the bike suitability ramp, at a score inside each band, so
// the legend matches the map layer. Kept under the 'stress' id internally.

const suitabilityCategory = (labelKey: string, group: string, score: number): ProfileCategory => ({
  labelKey, group, color: bikeSuitabilityColor(score), caseColor: bikeSuitabilityColor(score, 0.35),
})

export const STRESS_CATEGORIES: Record<string, ProfileCategory> = {
  very_high: suitabilityCategory('directions.colorBy.stress.veryComfortable', 'very_high', 90),
  high:      suitabilityCategory('directions.colorBy.stress.comfortable', 'high', 72),
  moderate:  suitabilityCategory('directions.colorBy.stress.moderate', 'moderate', 57),
  low:       suitabilityCategory('directions.colorBy.stress.stressful', 'low', 40),
  very_low:  suitabilityCategory('directions.colorBy.stress.veryStressful', 'very_low', 15),
  unknown:   { labelKey: 'directions.colorBy.unknown', color: '#c1a57b', caseColor: '#a18559', group: 'unknown' },
}

export const INFRASTRUCTURE_CATEGORIES: Record<string, ProfileCategory> = {
  path:      { labelKey: 'directions.colorBy.infrastructure.path', color: '#1f8a5b', caseColor: '#0f5536', group: 'path' },
  protected: { labelKey: 'directions.colorBy.infrastructure.protected', color: '#2fa36f', caseColor: '#17673f', group: 'protected' },
  lane:      { labelKey: 'directions.colorBy.infrastructure.lane', color: '#62c08f', caseColor: '#2f7f55', group: 'lane' },
  shared:    { labelKey: 'directions.colorBy.infrastructure.shared', color: '#a3cdb6', caseColor: '#5d8a72', group: 'shared' },
  none:      { labelKey: 'directions.colorBy.infrastructure.none', color: '#8f969c', caseColor: '#565c61', group: 'none' },
  unknown:   { labelKey: 'directions.colorBy.unknown', color: '#c1a57b', caseColor: '#a18559', group: 'unknown' },
}

const FACILITY_GROUPS: Record<string, string> = {
  path: 'path',
  track: 'protected', cyclestreet: 'protected',
  buffered_lane: 'lane', lane: 'lane',
  shared_path: 'shared', busway: 'shared', advisory: 'shared', shoulder: 'shared', sharrow: 'shared',
  none: 'none',
}

/** The infrastructure category of a Barrelman `bike_facility` value. */
export function getInfrastructureCategory(facility: string | undefined): ProfileCategory {
  return INFRASTRUCTURE_CATEGORIES[FACILITY_GROUPS[facility ?? ''] ?? 'unknown']
}

export function getSurfaceCategory(surface: string): ProfileCategory {
  return SURFACE_CATEGORIES[surface] || SURFACE_CATEGORIES.unknown
}

/** Classify an average slope (%) into an incline bucket */
export function getInclineCategory(averageSlope: number | undefined): ProfileCategory {
  if (averageSlope == null) return INCLINE_CATEGORIES.unknown
  if (averageSlope >= 8) return INCLINE_CATEGORIES.steep_up
  if (averageSlope >= 4) return INCLINE_CATEGORIES.moderate_up
  if (averageSlope >= 1) return INCLINE_CATEGORIES.gentle_up
  if (averageSlope > -1) return INCLINE_CATEGORIES.flat
  if (averageSlope > -4) return INCLINE_CATEGORIES.gentle_down
  if (averageSlope > -8) return INCLINE_CATEGORIES.moderate_down
  return INCLINE_CATEGORIES.steep_down
}

/**
 * Classify a bike-friendliness level from GraphHopper's `bike_priority`
 * encoded value (higher = friendlier; empirically ~0.4–1.3).
 *
 * Observed GH values for the `bike` profile:
 *   cycleway                  1.2–1.3
 *   residential / quiet road  1.1–1.2
 *   tertiary                  1.0–1.1
 *   footway (dismount)        0.9
 *   secondary                 0.7–0.9
 *   primary / trunk           ≤ 0.6
 *
 * `get_off_bike` edges are forced to the worst bucket regardless of the
 * raw bike_priority value, since they require dismounting.
 */
export function getStressCategory(
  bikePriority: number | undefined,
  getOffBike: boolean | undefined,
): ProfileCategory {
  if (getOffBike) return STRESS_CATEGORIES.very_low
  if (bikePriority == null) return STRESS_CATEGORIES.unknown
  if (bikePriority >= 1.2) return STRESS_CATEGORIES.very_high
  if (bikePriority >= 1.0) return STRESS_CATEGORIES.high
  if (bikePriority >= 0.9) return STRESS_CATEGORIES.moderate
  if (bikePriority >= 0.7) return STRESS_CATEGORIES.low
  return STRESS_CATEGORIES.very_low
}

/** A suitability score's band, drawn in the score's own colour as on the map layer. */
export function getSuitabilityCategory(score: number): ProfileCategory {
  const band = score >= 80 ? 'very_high' : score >= 65 ? 'high' : score >= 50 ? 'moderate' : score >= 30 ? 'low' : 'very_low'
  return { ...STRESS_CATEGORIES[band], color: bikeSuitabilityColor(score), caseColor: bikeSuitabilityColor(score, 0.35) }
}

import type { RouteEdgeSegment } from '@/types/directions.types'

/** Resolve the ProfileCategory for an edge segment given the active profile */
export function getEdgeCategory(
  profile: RouteProfileType,
  edge: RouteEdgeSegment,
): ProfileCategory {
  switch (profile) {
    case 'surface':
      return getSurfaceCategory(edge.surface || 'unknown')
    case 'incline':
      return getInclineCategory(edge.averageSlope)
    case 'stress':
      return edge.bikeSuitability != null
        ? getSuitabilityCategory(edge.bikeSuitability)
        : getStressCategory(edge.bikePriority, edge.getOffBike)
    case 'infrastructure':
      return getInfrastructureCategory(edge.bikeFacility)
    default:
      return { labelKey: 'directions.colorBy.unknown', color: '#c1a57b', caseColor: '#a18559', group: 'unknown' }
  }
}

/**
 * Check whether a category resolves to the "unknown" bucket (surface profile only).
 * For other profiles, "unknown" is determined per-edge via getEdgeCategory.
 */
export function isUnknownEdge(profile: RouteProfileType, surface: string): boolean {
  if (profile === 'surface') {
    const cat = SURFACE_CATEGORIES[surface]
    return !cat || cat.group === 'unknown'
  }
  return false
}

/**
 * Get color for an edge segment based on the active profile.
 * An optional `fallback` can be supplied; if the edge is "unknown" the fallback is returned instead.
 *
 * Overload 1 (legacy): pass `surface` string — works for the surface profile only.
 * Overload 2: pass the full RouteEdgeSegment — works for ALL profiles.
 */
export function getEdgeColor(
  profile: RouteProfileType,
  surfaceOrEdge: string | RouteEdgeSegment,
  fallback?: string,
): string {
  // Full-edge overload
  if (typeof surfaceOrEdge === 'object') {
    const edge = surfaceOrEdge
    const cat = getEdgeCategory(profile, edge)
    if (fallback && cat.group === 'unknown') return fallback
    return cat.color
  }
  // Legacy string overload (surface only)
  const surface = surfaceOrEdge
  if (fallback && isUnknownEdge(profile, surface)) return fallback
  return getSurfaceCategory(surface).color
}

/**
 * Get case (border) color for an edge segment based on the active profile.
 * An optional `fallback` can be supplied; if the edge is "unknown" the fallback is returned instead.
 *
 * Overload 1 (legacy): pass `surface` string — works for the surface profile only.
 * Overload 2: pass the full RouteEdgeSegment — works for ALL profiles.
 */
export function getEdgeCaseColor(
  profile: RouteProfileType,
  surfaceOrEdge: string | RouteEdgeSegment,
  fallback?: string,
): string {
  // Full-edge overload
  if (typeof surfaceOrEdge === 'object') {
    const edge = surfaceOrEdge
    const cat = getEdgeCategory(profile, edge)
    if (fallback && cat.group === 'unknown') return fallback
    return cat.caseColor
  }
  // Legacy string overload (surface only)
  const surface = surfaceOrEdge
  if (fallback && isUnknownEdge(profile, surface)) return fallback
  return getSurfaceCategory(surface).caseColor
}
