import type { SegmentState, TripRequest, TripWarning, Waypoint } from '../../../types/trip.types'

/** Warn when the assembled chain lands after the requested arrival. */
export function arrivalOvershootWarnings(
  request: TripRequest,
  arrivedAt: string,
): TripWarning[] {
  const target = getArrivalTarget(request)
  if (!target) return []

  const overshoot = Math.round(
    (new Date(arrivedAt).getTime() - new Date(target).getTime()) / 1000,
  )
  if (overshoot <= 0) return []

  return [{
    type: 'time_constraint_violated',
    waypointIndex: request.waypoints.length - 1,
    message: `Arrived ${Math.ceil(overshoot / 60)} min after requested arrival time`,
    overshootSeconds: overshoot,
  }]
}

/**
 * Arrival deadline for the trip: request-level preferredArrivalTime, or
 * the destination waypoint's arriveBy constraint.
 */
export function getArrivalTarget(request: TripRequest): string | null {
  return (
    request.preferredArrivalTime ||
    request.waypoints[request.waypoints.length - 1]?.arriveBy ||
    null
  )
}

/**
 * Apply per-waypoint time constraints (departAfter, arriveBy, dwellTime)
 * and return updated state + any warnings.
 */
export function applyWaypointTimeConstraints(
  waypoint: Waypoint,
  waypointIndex: number,
  state: SegmentState,
): { state: SegmentState; warnings: TripWarning[] } {
  const warnings: TripWarning[] = []
  let currentTime = new Date(state.currentTime).getTime()

  // Check arriveBy — warn if we arrived after the requested time
  if (waypoint.arriveBy) {
    const arriveByTime = new Date(waypoint.arriveBy).getTime()
    if (currentTime > arriveByTime) {
      const overshoot = Math.round((currentTime - arriveByTime) / 1000)
      warnings.push({
        type: 'time_constraint_violated',
        waypointIndex,
        message: `Arrived ${Math.ceil(overshoot / 60)} min after requested arrival time`,
        overshootSeconds: overshoot,
      })
    }
  }

  // Apply dwellTime — time spent at this waypoint before continuing
  if (waypoint.dwellTime && waypoint.dwellTime > 0) {
    currentTime += waypoint.dwellTime * 60 * 1000 // minutes → ms
  }

  // Enforce departAfter — don't leave before the specified time
  if (waypoint.departAfter) {
    const departAfterTime = new Date(waypoint.departAfter).getTime()
    if (currentTime < departAfterTime) {
      // Wait until the departure time
      currentTime = departAfterTime
    }
  }

  return {
    state: {
      ...state,
      currentTime: new Date(currentTime).toISOString(),
    },
    warnings,
  }
}
