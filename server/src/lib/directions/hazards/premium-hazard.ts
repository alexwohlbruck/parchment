import type { RouteHazardKind } from '../../../types/unified-routing.types'

const PREMIUM_KINDS = new Set<RouteHazardKind>(['rough_surface', 'dismount', 'ferry', 'toll', 'speed_camera', 'traffic_calming', 'movable_bridge', 'bike_lane_start', 'bike_track_start'])

/** Whether a kind is gated; everything that warns of risk to someone stays free. */
export function isPremiumHazard(kind: RouteHazardKind): boolean {
  return PREMIUM_KINDS.has(kind)
}
