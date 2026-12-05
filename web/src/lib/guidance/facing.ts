// Which way the traveller faces. On foot the phone's compass leads; on a bike it
// leads only while they dawdle; anyone heading against the route shows their course.

import { compassReliable } from '@/lib/directions/start-motion'
import { facesAway } from './turn-around'
import { angleDelta, createSpring, normalizeDeg, stepAngleSpring, stepSpring } from './spring'

/** Modes where the phone is in hand or on the bars, so it points the way the traveller does. */
const COMPASS_MODES = new Set(['walking', 'cycling', 'biking'])
/** At or below this the compass alone sets the facing; at `COURSE_SPEED` the route does. */
const COMPASS_SPEED = 0.5
const COURSE_SPEED = 1.2
/** Tilt of a phone being looked at; beyond it the phone is likely upright in a pocket or face down. */
const MIN_TILT = -15
const MAX_TILT = 75
const COMPASS_SMOOTH_SEC = 0.25
const WEIGHT_SMOOTH_SEC = 0.4
/** Compass wobble the camera ignores, degrees. */
export const CAMERA_DEAD_BAND = 10

export interface CompassReading {
  heading: number | null
  /** Degrees of uncertainty; negative when uncalibrated, null when the platform gives none. */
  accuracy: number | null
  /** Front-back tilt towards the viewer, degrees: 0 flat, 90 upright. */
  tilt: number | null
}

export interface Facing {
  /** The puck's bearing. Null when neither the route, the course nor the compass says. */
  bearing: number | null
  compass: number | null
  /** How far the camera turns from the route towards the compass: 0 … 1. */
  weight: number
}

export interface FacingInput {
  /** Null when the puck's course is unknown. */
  routeBearing: number | null
  /** GPS course, only while it is trustworthy. */
  course: number | null
  speed: number
  mode: string
  compass: CompassReading
}

function finite(value: number | null): value is number {
  return value != null && Number.isFinite(value)
}

export function compassUsable({ heading, accuracy, tilt }: CompassReading): boolean {
  if (!finite(heading)) return false
  if (!compassReliable(accuracy)) return false
  return tilt == null || (tilt >= MIN_TILT && tilt <= MAX_TILT)
}

type WeightInput = Pick<FacingInput, 'speed' | 'mode' | 'compass'>

/** How far the camera turns towards the compass. */
export function compassWeight({ speed, mode, compass }: WeightInput): number {
  if (!COMPASS_MODES.has(mode) || !compassUsable(compass)) return 0
  const t = (speed - COMPASS_SPEED) / (COURSE_SPEED - COMPASS_SPEED)
  return 1 - Math.min(1, Math.max(0, t))
}

/** How far the puck turns towards the compass: a walker's phone points their way at any pace. */
export function puckCompassWeight(input: WeightInput): number {
  if (input.mode === 'walking' && compassUsable(input.compass)) return 1
  return compassWeight(input)
}

/** The route's bearing, unless the traveller is plainly moving against it. */
export function travelBearing(routeBearing: number | null, course: number | null): number | null {
  if (!finite(course)) return routeBearing
  return routeBearing == null || facesAway(course, routeBearing) ? course : routeBearing
}

export function blendAngle(from: number, to: number, weight: number): number {
  return normalizeDeg(from + angleDelta(from, to) * weight)
}

/** Keeps `held` until `target` strays more than `band` from it. */
export function holdBearing(held: number | null, target: number, band = CAMERA_DEAD_BAND): number {
  return held == null || Math.abs(angleDelta(held, target)) > band ? target : held
}

export class FacingFilter {
  private compass = createSpring(0)
  private hasCompass = false
  private cameraWeight = createSpring(0)
  private puckWeight = createSpring(0)
  private lastT: number | null = null

  update(input: FacingInput, t: number): Facing {
    const dt = this.lastT == null ? 0 : Math.min(0.2, Math.max(0, t - this.lastT))
    this.lastT = t

    const cameraTarget = compassWeight(input)
    const puckTarget = puckCompassWeight(input)
    const heading = input.compass.heading
    if (puckTarget > 0 && finite(heading)) {
      if (this.hasCompass) stepAngleSpring(this.compass, heading, COMPASS_SMOOTH_SEC, dt)
      else this.compass = createSpring(normalizeDeg(heading))
      this.hasCompass = true
    }
    const step = (spring: ReturnType<typeof createSpring>, target: number) =>
      this.hasCompass ? Math.min(1, Math.max(0, stepSpring(spring, target, WEIGHT_SMOOTH_SEC, dt))) : 0
    const weight = step(this.cameraWeight, cameraTarget)
    const puckWeight = step(this.puckWeight, puckTarget)
    const compass = this.hasCompass ? this.compass.value : null

    let bearing = travelBearing(input.routeBearing, input.course)
    if (compass != null && puckWeight > 0) bearing = bearing == null ? compass : blendAngle(bearing, compass, puckWeight)
    return { bearing, compass, weight }
  }

  reset(): void {
    this.hasCompass = false
    this.cameraWeight = createSpring(0)
    this.puckWeight = createSpring(0)
    this.lastT = null
  }
}
