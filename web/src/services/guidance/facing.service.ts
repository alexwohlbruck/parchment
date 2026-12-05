// The traveller's facing for the frame being drawn, shared by the puck, the
// vehicle and the camera so they never disagree.

import { FRAME_SEC, guidanceEngine } from './guidance-engine.service'
import { useOrientationService } from '@/services/device/orientation.service'
import { FacingFilter, type Facing } from '@/lib/guidance/facing'
import { segmentAt } from '@/lib/guidance/nav-route'
import { headingKnown } from '@/lib/guidance/vehicle-indicator'
import { MIN_COURSE_SPEED } from '@/lib/directions/start-motion'

/** A course older than this no longer says which way the traveller is going. */
const COURSE_MAX_AGE_SEC = 4

function courseAt(t: number): number | null {
  const fix = guidanceEngine.diagnostics?.lastFix
  if (!fix || fix.heading == null || fix.speed == null || fix.speed < MIN_COURSE_SPEED) return null
  return t - fix.t <= COURSE_MAX_AGE_SEC ? fix.heading : null
}

const filter = new FacingFilter()
let last: { t: number; facing: Facing | null } | null = null

export function sampleFacing(t = Date.now() / 1000): Facing | null {
  if (last && Math.abs(t - last.t) < FRAME_SEC) return last.facing
  const puck = guidanceEngine.sample(t)
  const route = guidanceEngine.route
  let facing: Facing | null = null
  if (puck && route) {
    const orientation = useOrientationService()
    facing = filter.update({
      routeBearing: headingKnown(puck) ? puck.bearing : null,
      course: courseAt(t),
      speed: puck.speed,
      mode: segmentAt(route, puck.s)?.mode ?? 'driving',
      compass: {
        heading: orientation.heading.value,
        accuracy: orientation.headingAccuracy.value,
        tilt: orientation.tilt.value,
      },
    }, t)
  } else {
    filter.reset()
  }
  last = { t, facing }
  return facing
}
