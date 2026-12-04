import { metersPerPixel } from './camera-framing'

/** The fastest the camera draws while it turns or zooms, roughly a 60 Hz display. */
export const MIN_FRAME_MS = 16
/** Sliding straight on, it never needs more than 30 fps. */
export const MIN_PAN_FRAME_MS = 33
/** With the next turn this many seconds off or more, the map is only scrolling straight on. */
export const CRUISE_SECONDS = 20
/** Cruising, the view steps twice as far between frames, at no more than 10 fps. */
const CRUISE_STEP_GAIN = 2
export const MIN_CRUISE_FRAME_MS = 100
/** Edge swing above this, px/s, is a camera still settling, which wants every frame it can get. */
const CRUISE_SWING_PX_PER_SEC = 4
/** Following, labels ride the map between placements, so they are placed no more often than this. */
export const FOLLOW_PLACEMENT_MS = 600
/** Moving, however slowly, the map still steps at least this often. */
export const MAX_MOVING_FRAME_MS = 500
/** At a standstill: enough to keep the puck and labels current. */
export const STILL_FRAME_MS = 1000
/** Screen motion under this, px/s, is a standstill. */
const STILL_PX_PER_SEC = 0.5
/** How far a point near the screen's edge sits from its centre, CSS px. */
const EDGE_RADIUS_PX = 400
/** Ground nearer the bottom of a pitched view slides faster than at its centre. */
const PITCH_GAIN = 1.5

export interface CameraMotion {
  /** m/s along the route. */
  speed: number
  zoom: number
  lat: number
  pitch: number
  /** Spring velocities: zoom levels, degrees and degrees per second. */
  zoomVelocity: number
  bearingVelocity: number
  pitchVelocity: number
}

/** How fast the view slides across the screen, and how fast its edges swing as it turns, tilts and zooms; CSS px/s. */
export function screenSpeed(motion: CameraMotion): { pan: number; swing: number } {
  const pitchGain = 1 + (PITCH_GAIN - 1) * Math.min(1, motion.pitch / 60)
  const rad = Math.PI / 180
  return {
    pan: (motion.speed / metersPerPixel(motion.zoom, motion.lat)) * pitchGain,
    swing:
      (Math.abs(motion.bearingVelocity) * rad + Math.abs(motion.pitchVelocity) * rad + Math.abs(motion.zoomVelocity) * Math.LN2) *
      EDGE_RADIUS_PX,
  }
}

/** The frame interval that moves the view by about `stepPx` a frame; coarser while `cruising` between turns. */
export function frameIntervalFor(motion: CameraMotion, stepPx: number, cruising = false): number {
  const { pan, swing } = screenSpeed(motion)
  const pxPerSec = pan + swing
  if (pxPerSec < STILL_PX_PER_SEC) return STILL_FRAME_MS
  if (swing > pan) return Math.min(MAX_MOVING_FRAME_MS, Math.max(MIN_FRAME_MS, (1000 * stepPx) / pxPerSec))
  const calm = cruising && swing < CRUISE_SWING_PX_PER_SEC
  const floor = calm ? MIN_CRUISE_FRAME_MS : MIN_PAN_FRAME_MS
  const step = calm ? stepPx * CRUISE_STEP_GAIN : stepPx
  return Math.min(MAX_MOVING_FRAME_MS, Math.max(floor, (1000 * step) / pxPerSec))
}
