// Words for an announcement. `t` is the app's i18n function, passed in so the
// builder stays testable and framework-free.

import { maneuverKind } from '@/lib/directions/maneuver'
import type { RouteInstruction } from '@/types/directions.types'
import type { Announcement, BoardingCue } from './announcements'
import { waitMinutes } from '@/lib/transit/station/boarding'
import { bannerDistance } from './guidance-display'
import type { Handoff } from './handoff'
import { formatDurationLong } from '@/lib/time-format'
import { inline } from './instructions/instruction-text'
import { STATION_STEP_TYPES } from './station-steps'
import { canonicalMode } from '@/lib/directions/travel-mode'
import type { Translate } from '@/lib/i18n/translate.types'

/** Miles or kilometres as said aloud: quarters under one, halves under ten, whole beyond. */
function longDistance(value: number, unit: 'mile' | 'kilometer', t: Translate): string {
  const u = (key: string, named?: Record<string, unknown>) => t(`guidance.voice.units.${key}`, named)
  if (value < 0.9) {
    const quarters = Math.min(3, Math.max(1, Math.round(value * 4)))
    return u(`${unit}Fraction.${quarters}`)
  }
  const whole = value >= 9.75 ? Math.round(value) : Math.round(value * 2) / 2
  if (whole === 1) return u(unit)
  if (whole === 1.5) return u(`${unit}AndHalf`)
  if (whole % 1) return u(`${unit}sAndHalf`, { value: Math.floor(whole) })
  return u(`${unit}s`, { value: whole })
}

/** A distance as a person would say it: feet and metres as the banner shows them, "half a mile" beyond. */
export function spokenDistance(meters: number, metric: boolean, t: Translate): string {
  const { value, unit } = bannerDistance(meters, metric)
  if (unit === 'mi') return longDistance(Number(value), 'mile', t)
  if (unit === 'km') return longDistance(Number(value), 'kilometer', t)
  return t(`guidance.voice.units.${unit === 'ft' ? 'feet' : 'meters'}`, { value })
}

function maneuverPhrase(instruction: RouteInstruction, t: Translate): string {
  const kind = maneuverKind(instruction)
  if (kind === 'board') return t('guidance.voice.maneuvers.boardAt', { stop: instruction.streetName ?? '' })
  if (STATION_STEP_TYPES.has(instruction.type)) return t(`guidance.voice.maneuvers.${instruction.type}`)
  const action = kind === 'roundabout' && instruction.exitNumber
    ? t('guidance.voice.maneuvers.roundaboutExit', { exit: instruction.exitNumber })
    : t(`guidance.voice.maneuvers.${kind}`)
  const road = instruction.streetName || instruction.streetRef
  return road ? t('guidance.voice.onto', { action, road }) : action
}

/** The words on the handoff card, which are also what's spoken. */
export function handoffText(handoff: Handoff, t: Translate): string {
  const duration = formatDurationLong(handoff.nextDuration)
  const mode = t(`guidance.handoff.modes.${canonicalMode(handoff.nextMode)}`)
  const place = handoff.nextEnd
  const base = t(`guidance.handoff.${handoff.kind}`, { station: handoff.station ?? '', mode })
  const then = place
    ? t('guidance.handoff.thenTo', { mode, duration, place })
    : t('guidance.handoff.then', { mode, duration })
  return `${base}, ${then}`
}

/** "Board near the front for the Canal St exit", or the walk there while the train is a few minutes off. */
export function boardingCueText(cue: BoardingCue, t: Translate): string {
  const section = t(`directions.station.section.${cue.section}`)
  const target = cue.target && t(`guidance.transit.voice.target.${cue.target.kind}`, { name: cue.target.name })
  if (cue.waitSeconds != null) {
    const duration = formatDurationLong(waitMinutes(cue.waitSeconds) * 60)
    return target
      ? t('guidance.transit.voice.waitWalkFor', { duration, section, target })
      : t('guidance.transit.voice.waitWalk', { duration, section })
  }
  return target ? t('guidance.transit.voice.boardNearFor', { section, target }) : t('guidance.transit.voice.boardNear', { section })
}

export function announcementText(announcement: Announcement, metric: boolean, t: Translate): string {
  switch (announcement.kind) {
    case 'start': {
      const heading = t(`guidance.voice.headings.${announcement.heading}`)
      const action = announcement.step && maneuverKind(announcement.step.instruction) !== 'straight'
        ? maneuverPhrase(announcement.step.instruction, t)
        : announcement.road
          ? t('guidance.voice.headOn', { heading, road: announcement.road })
          : t('guidance.voice.head', { heading })
      if (!announcement.then) return action
      const next = t('guidance.voice.in', {
        distance: spokenDistance(announcement.then.startDistance, metric, t),
        action: inline(maneuverPhrase(announcement.then.instruction, t)),
      })
      return t('guidance.voice.then', { action, next: inline(next) })
    }
    case 'reroute':
      return t('guidance.voice.rerouting')
    case 'turn-around': {
      const heading = t(`guidance.voice.headings.${announcement.heading}`)
      return announcement.road
        ? t('guidance.voice.turnAroundOn', { heading, road: announcement.road })
        : t('guidance.voice.turnAround', { heading })
    }
    case 'dock-switch':
      return t('guidance.docks.voice.switched', { station: announcement.station })
    case 'hazard':
      return t(`guidance.voice.hazards.${announcement.hazard.kind}`)
    case 'handoff':
      return handoffText(announcement.handoff, t)
    case 'transit': {
      const { event, line, headsign, direction, stop } = announcement
      if (event === 'wait') {
        const board = direction
          ? t('guidance.transit.voice.boardSigned', { line, direction })
          : headsign ? t('guidance.transit.voice.boardToward', { line, headsign }) : t('guidance.transit.voice.board', { line })
        return announcement.boarding ? `${board}. ${boardingCueText(announcement.boarding, t)}` : board
      }
      return t(`guidance.transit.voice.${event}`, { line, stop })
    }
    case 'border':
      return t('guidance.voice.welcome', { region: announcement.region })
    case 'station-step':
      return announcement.text
    case 'vehicle-question':
      return t(`guidance.transit.whichVehicle.${announcement.vehicle}`)
    case 'arrived':
      return announcement.side
        ? t(`guidance.voice.arrivedSide.${announcement.side}`)
        : t('guidance.voice.arrived')
    case 'arrive': {
      const distance = spokenDistance(announcement.distance, metric, t)
      return announcement.side
        ? t(`guidance.voice.arriveSide.${announcement.side}`, { distance })
        : t('guidance.voice.arrive', { distance })
    }
    case 'maneuver': {
      const { phase, step, distance, then } = announcement
      if (phase === 'continue') {
        const road = step.instruction.streetName || step.instruction.streetRef
        const length = spokenDistance(distance, metric, t)
        return road ? t('guidance.voice.continueOn', { road, distance: length }) : t('guidance.voice.continue', { distance: length })
      }
      const action = maneuverPhrase(step.instruction, t)
      if (phase === 'now') {
        const spoken = then ? t('guidance.voice.then', { action, next: inline(maneuverPhrase(then.instruction, t)) }) : action
        return announcement.pedestrians ? t('guidance.voice.watchPedestrians', { action: spoken }) : spoken
      }
      return t('guidance.voice.in', { distance: spokenDistance(distance, metric, t), action: inline(action) })
    }
  }
}

const TURN_KINDS = new Set(['left', 'right', 'slight-left', 'slight-right', 'sharp-left', 'sharp-right', 'uturn', 'keep-left', 'keep-right'])

/**
 * The prompt at a maneuver, minus what the warning before it already said: the
 * bare turn ("Turn left") in place of the sentence heard, or nothing at all.
 * `own` is the prompt without the maneuver chained after it.
 */
export function unrepeated(text: string, own: string, said: string | undefined, instruction: RouteInstruction, t: Translate): string | null {
  if (!said?.toLocaleLowerCase().includes(inline(own).toLocaleLowerCase())) return text
  const rest = text.startsWith(own) ? text.slice(own.length) : null
  if (rest == null) return text
  const kind = maneuverKind(instruction)
  const bare = TURN_KINDS.has(kind) ? t(`guidance.voice.maneuvers.${kind}`) : null
  if (bare && bare !== own) return bare + rest
  // A chained maneuver can't be said without the one before it.
  return rest ? text : null
}
