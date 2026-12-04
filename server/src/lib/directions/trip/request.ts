import type { Mode, SelectedMode, TripRequest, Waypoint } from '../../../types/trip.types'
import { strategyMode, type CarriedVehicle } from './strategy'

/**
 * Turn one waypoint pair into a standalone two-stop request.
 *
 * Time constraints on `from` are already spent — the caller folded them
 * into `departAt` — and the trip-level arrival target is dropped: planning
 * a later leg backwards from it would happily depart before the previous
 * leg lands. Overshoot is reported as a warning on the assembled chain.
 *
 * `strategy` narrows what the leg even plans. Extending a walking journey
 * has no use for park-and-ride candidates, and planning them costs a MOTIS
 * query per stop per strategy.
 */
export function buildLegRequest(
  request: TripRequest,
  from: Waypoint,
  to: Waypoint,
  departAt: string,
  carried: CarriedVehicle | null,
  strategy?: string,
): TripRequest {
  const origin: Waypoint = {
    ...from, departAfter: undefined, dwellTime: undefined, arriveBy: undefined,
  }
  const destination: Waypoint = { ...to, arriveBy: undefined }

  return {
    ...request,
    waypoints: [origin, destination],
    preferredDepartureTime: departAt,
    preferredArrivalTime: undefined,
    selectedMode:
      (carried && !strategy?.includes('transit') ? carried.mode : null)
      ?? (strategy ? strategyMode(strategy) : null)
      ?? carried?.mode
      ?? request.selectedMode,
    // Mid-journey the rider is wherever the last leg left them, so the
    // only vehicle in reach is the one they brought. Carrying the saved
    // ones forward would route this leg from the driveway at home.
    availableVehicles: strategy
      ? (carried?.vehicle ? [carried.vehicle] : [])
      : request.availableVehicles,
    ...(carried?.vehicle?.location && {
      routingPreferences: { ...request.routingPreferences, useKnownVehicleLocations: true },
    }),
  }
}

/**
 * Determine which modes to generate based on user selection
 * Walking is always included as it can be combined with any mode
 */
export function modesToGenerate(selectedMode: SelectedMode | undefined, hasRideshare: boolean): Mode[] {
  switch (selectedMode) {
    case 'multi': {
      // Multi-modal: generate all available modes
      const modes: Mode[] = ['walking', 'driving', 'biking', 'transit']
      if (hasRideshare) modes.push('rideshare')
      return modes
    }
    case 'walking':
      return ['walking']
    case 'driving':
      return ['walking', 'driving']
    case 'biking':
      return ['walking', 'biking']
    case 'transit':
      return ['transit']
    case 'rideshare':
      return hasRideshare ? ['rideshare'] : []
    default:
      return ['walking', 'driving', 'biking']
  }
}

/**
 * Validate trip request
 */
export function validateRequest(request: TripRequest): void {
  if (!request.waypoints || request.waypoints.length < 2) {
    throw new Error('Trip request must have at least 2 waypoints')
  }

  for (const waypoint of request.waypoints) {
    if (
      !waypoint.location ||
      typeof waypoint.location.lat !== 'number' ||
      typeof waypoint.location.lng !== 'number'
    ) {
      throw new Error('All waypoints must have valid coordinates')
    }
  }
}
