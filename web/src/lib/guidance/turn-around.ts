// Walkers and slow cyclists are routed without regard to which way they face,
// so guidance tells them to turn round when they start off facing away, or
// whenever they set off the wrong way along the route.

import { holdsStartHeading } from '@server/lib/directions/start-heading'
import { MIN_COURSE_SPEED } from '@/lib/directions/start-motion'
import { angleDelta, normalizeDeg } from './spring'

export const TURN_AROUND_DEGREES = 110
export const ALIGNED_DEGREES = 60
/** Progress along the route that shows the traveller found the way. */
const UNDER_WAY_METERS = 30
/** Modes told when they head the wrong way along the route; drivers get a reroute instead. */
const WRONG_WAY_MODES = new Set(['walking', 'cycling', 'biking'])
/** How long a traveller must keep moving the wrong way before being told. */
const WRONG_WAY_SEC = 4

export const CARDINALS = ['north', 'northeast', 'east', 'southeast', 'south', 'southwest', 'west', 'northwest'] as const
export type Cardinal = (typeof CARDINALS)[number]

export function cardinal(bearing: number): Cardinal {
  return CARDINALS[Math.round(normalizeDeg(bearing) / 45) % 8]
}

/** Whether `mode` is routed without the start heading, so the traveller may need to turn round. */
export function turnsRound(mode: string, speed: number | null): boolean {
  return (mode === 'walking' || mode === 'cycling' || mode === 'biking') && !holdsStartHeading(mode, speed)
}

export function facesAway(heading: number, routeBearing: number): boolean {
  return Math.abs(angleDelta(heading, routeBearing)) > TURN_AROUND_DEGREES
}

export interface TravelPose {
  mode: string
  speed: number | null
  heading: number | null
  routeBearing: number
  /** Distance along the route. */
  s: number
  /** Seconds. */
  t: number
}

/** Raises a turn-around when the traveller faces away at the start, or heads the wrong way later on. */
export class TurnAroundWatch {
  private atStart = true
  private raised = false
  private awaySince: number | null = null

  constructor(private readonly startS = 0) {}

  get active(): boolean {
    return this.raised
  }

  /** True the moment a turn-around is raised. */
  update({ mode, speed, heading, routeBearing, s, t }: TravelPose): boolean {
    if (!turnsRound(mode, speed) || s - this.startS > UNDER_WAY_METERS) this.atStart = false
    if (!WRONG_WAY_MODES.has(mode)) return this.clear()
    if (heading == null) return false
    const delta = Math.abs(angleDelta(heading, routeBearing))
    if (delta < ALIGNED_DEGREES) {
      this.atStart = false
      return this.clear()
    }
    if (delta <= TURN_AROUND_DEGREES || this.raised) {
      this.awaySince = null
      return false
    }
    if (this.atStart) return this.raise()
    if ((speed ?? 0) < MIN_COURSE_SPEED) {
      this.awaySince = null
      return false
    }
    this.awaySince ??= t
    return t - this.awaySince >= WRONG_WAY_SEC ? this.raise() : false
  }

  private raise(): true {
    this.raised = true
    this.awaySince = null
    return true
  }

  private clear(): false {
    this.raised = false
    this.awaySince = null
    return false
  }
}
