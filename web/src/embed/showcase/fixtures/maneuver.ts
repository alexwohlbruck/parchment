/**
 * North on Vine Street in Hollywood, a right onto Sunset Boulevard coming up,
 * then the Hollywood Palladium. About 0.2 mi out, at the 35 mph limit.
 */
import type { GuidanceProgress } from '@/stores/guidance/guidance.store'
import type { LanePlan } from '@/lib/guidance/lanes'
import type { NavStep } from '@/lib/guidance/nav-route'

const turn: NavStep = {
  index: 4,
  segmentIndex: 0,
  startDistance: 2400,
  instruction: {
    type: 'turn',
    modifier: 'right',
    text: 'Turn right onto Sunset Boulevard',
    streetName: 'Sunset Boulevard',
    coordinate: { lng: -118.3267, lat: 34.0981 },
    distance: 210,
    duration: 35,
  },
}

const arrive: NavStep = {
  index: 5,
  segmentIndex: 0,
  startDistance: 2610,
  instruction: {
    type: 'destination',
    text: 'Arrive at Hollywood Palladium',
    coordinate: { lng: -118.3245, lat: 34.0980 },
    distance: 0,
    duration: 0,
  },
}

/** About 0.2 mi out, centred in the turn lane. */
export const progress: GuidanceProgress = {
  remainingSeconds: 95,
  remainingMeters: 530,
  stepIndex: 3,
  next: turn,
  then: arrive,
  distanceToNext: 322,
  speedLimitKmh: 56,
  puck: {
    position: { lng: -118.3267, lat: 34.0952 },
    bearing: 0,
    s: 2078,
    speed: 13,
    snapped: true,
    stepIndex: 3,
    estimated: false,
  },
  turnAround: null,
}

/** Left, through, and a right-only lane to be in. */
export const lanes: LanePlan = {
  lanes: [
    { arrows: ['left', 'through'], valid: false, recommended: false },
    { arrows: ['through'], valid: false, recommended: false },
    { arrows: ['right'], valid: true, recommended: true },
  ],
}
