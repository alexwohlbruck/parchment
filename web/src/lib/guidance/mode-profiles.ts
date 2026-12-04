// Everything guidance tunes per way of travelling, in one place.

import { canonicalMode } from '@/lib/directions/travel-mode'

export interface ModeProfile {
  /** Speed prompts and framing are sized for when the traveller is slower. */
  baseSpeed: number
  /** Distance from the leg's end that counts as arrived. */
  arrivalRadius: number
  /** Distance from a segment's end at which its handoff card shows. */
  handoffRadius: number
  /** Kalman jerk noise: higher follows sharper speed changes. */
  jerkSigma: number
  /** Below this reported speed a fix counts as stationary. */
  stillSpeed: number
  /** Fastest plausible travel, m/s; a fix implying more is a glitch. */
  maxSpeed: number
  /** What dead reckoning settles to when nothing says how fast the traveller is going. */
  coastSpeed: number
  camera: {
    minAhead: number
    maxAhead: number
    minZoom: number
    maxZoom: number
    minManeuverZone: number
    pitchScale: number
  }
  /** Which speed widgets the screen shows. */
  speedometer: boolean
  speedLimit: boolean
}

export const MODE_PROFILES: Record<string, ModeProfile> = {
  driving: {
    baseSpeed: 13.9,
    arrivalRadius: 30,
    handoffRadius: 40,
    jerkSigma: 1.5,
    stillSpeed: 0.7,
    maxSpeed: 45,
    coastSpeed: 8,
    camera: { minAhead: 150, maxAhead: 2000, minZoom: 13, maxZoom: 17.5, minManeuverZone: 180, pitchScale: 1 },
    speedometer: true,
    speedLimit: true,
  },
  cycling: {
    baseSpeed: 5,
    arrivalRadius: 20,
    handoffRadius: 30,
    jerkSigma: 1,
    stillSpeed: 0.5,
    maxSpeed: 12,
    coastSpeed: 3,
    camera: { minAhead: 90, maxAhead: 600, minZoom: 15, maxZoom: 18, minManeuverZone: 80, pitchScale: 0.9 },
    speedometer: true,
    speedLimit: false,
  },
  walking: {
    baseSpeed: 1.4,
    arrivalRadius: 15,
    handoffRadius: 20,
    jerkSigma: 0.5,
    stillSpeed: 0.3,
    maxSpeed: 2.5,
    coastSpeed: 1,
    camera: { minAhead: 50, maxAhead: 250, minZoom: 16.5, maxZoom: 18.5, minManeuverZone: 40, pitchScale: 0.8 },
    speedometer: false,
    speedLimit: false,
  },
  transit: {
    baseSpeed: 10,
    arrivalRadius: 40,
    handoffRadius: 40,
    jerkSigma: 1.5,
    stillSpeed: 0.7,
    maxSpeed: 40,
    coastSpeed: 6,
    camera: { minAhead: 300, maxAhead: 2500, minZoom: 12.5, maxZoom: 16.5, minManeuverZone: 0, pitchScale: 0.6 },
    speedometer: false,
    speedLimit: false,
  },
}

/** Server and client spell modes a few ways; bike-share rides are cycling. */
export function modeProfile(mode: string): ModeProfile {
  const key = canonicalMode(mode)
  return MODE_PROFILES[key] ?? MODE_PROFILES.driving
}
