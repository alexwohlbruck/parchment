import type { RideStop, TransitStage } from './transit-progress'

/** No fix for this long: the traveller can't be seen, as underground. */
export const OUT_OF_SIGHT_MS = 30_000

/**
 * The ride the traveller is on: riding, still on the line past their stop, or
 * gone with a vehicle that left while they were out of sight.
 * `puckSegment` is the segment the puck is in; `fixAgeMs` is null without a fix.
 */
export function aboardSegment(stage: TransitStage | null, puckSegment: number | null, fixAgeMs: number | null): number | null {
  switch (stage?.kind) {
    case 'riding':
      return stage.segmentIndex
    case 'missed-stop':
      return puckSegment === stage.segmentIndex ? stage.segmentIndex : null
    case 'missed-vehicle':
      return fixAgeMs == null || fixAgeMs > OUT_OF_SIGHT_MS ? stage.segmentIndex : null
    default:
      return null
  }
}

/** Where and when a ride's estimate starts: at the first stop on departure if the vehicle left unseen, else here and now. */
export function rideStart(stage: TransitStage, stops: RideStop[], puckS: number, nowMs: number): { s: number; t: number } {
  return stage.kind === 'missed-vehicle' ? { s: stops[0].s, t: stage.departureMs } : { s: puckS, t: nowMs }
}
