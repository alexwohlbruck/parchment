import type { CarriedVehicle, Mode, SelectedMode, TripRequest, Waypoint } from '../../../types/trip.types'
import type { TripModeToken } from '../../../types/departure-profile.types'
import { strategyMode } from './strategy'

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
 * A hop planned on its own that carries on from an earlier one.
 *
 * The rider is wherever the last leg left them, holding only what it left
 * them: a car or bike they don't have can't be ridden, and the saved ones
 * are back home.
 */
export function continuingLegRequest(request: TripRequest): TripRequest {
  if (request.heldVehicle === undefined) return request
  const held = request.heldVehicle
  const excluded = new Set<TripModeToken>(request.excludedModes)
  if (held?.mode !== 'driving') excluded.add('driving')
  if (held?.mode !== 'biking') excluded.add('biking')

  return {
    ...request,
    excludedModes: [...excluded],
    availableVehicles: held?.vehicle ? [held.vehicle] : [],
    ...(held?.vehicle?.location && {
      routingPreferences: { ...request.routingPreferences, useKnownVehicleLocations: true },
    }),
  }
}

/** Beyond these straight-line distances nobody walks or cycles the whole way,
 *  and routing it costs GraphHopper seconds and gigabytes of heap per query. */
export const MAX_WALKING_TRIP_M = 100_000
export const MAX_BIKING_TRIP_M = 300_000

const MAX_TRIP_M: Partial<Record<Mode, number>> = {
  walking: MAX_WALKING_TRIP_M,
  biking: MAX_BIKING_TRIP_M,
}

/** Whether a trip this long can be made by `mode` from end to end. */
export function withinModeReach(mode: Mode, distanceM: number): boolean {
  return distanceM <= (MAX_TRIP_M[mode] ?? Infinity)
}

/**
 * Determine which modes to generate based on user selection and trip length.
 * Walking accompanies every tab, until the trip is too long to walk.
 */
export function modesToGenerate(selectedMode: SelectedMode | undefined, distanceM = 0): Mode[] {
  return modesForTab(selectedMode).filter((mode) => withinModeReach(mode, distanceM))
}

function modesForTab(selectedMode: SelectedMode | undefined): Mode[] {
  switch (selectedMode) {
    case 'multi':
      return ['walking', 'driving', 'biking', 'transit']
    case 'walking':
      return ['walking']
    case 'driving':
      return ['walking', 'driving']
    case 'biking':
      return ['walking', 'biking']
    case 'transit':
      return ['transit']
    case 'rideshare':
      return []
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
