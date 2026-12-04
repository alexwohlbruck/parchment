import type { BoardingPosition } from '@server/types/station-guidance.types'
import { boardingTarget, waitWalkSeconds } from '@/lib/transit/station/boarding'
import type { Announcement } from './announcements'
import type { TransitEvent, TransitStage } from './transit-progress'

export interface AnnouncedRide {
  lineName?: string
  headsign?: string
  directionLabel?: string
  boardingPosition?: BoardingPosition | null
}

/** What to say for a transit event: the line, the stop it concerns, and where to stand while waiting. */
export function transitAnnouncement(
  stage: TransitStage,
  event: TransitEvent,
  ride: AnnouncedRide | undefined,
  nowMs: number,
): Extract<Announcement, { kind: 'transit' }> {
  const stop = stage.kind === 'riding' || stage.kind === 'missed-stop' ? stage.alight : stage.stop
  const position = ride?.boardingPosition
  const boarding =
    stage.kind === 'wait' && position
      ? { section: position.section, target: boardingTarget(position), waitSeconds: waitWalkSeconds(position, stage.departureMs, nowMs) }
      : undefined
  return { kind: 'transit', event, line: ride?.lineName ?? '', headsign: ride?.headsign, direction: ride?.directionLabel, stop, boarding }
}

/** Events the rider must not miss, felt as well as heard. */
export function isPressingTransitEvent(event: TransitEvent): boolean {
  return event === 'alight-now' || event.startsWith('missed')
}
