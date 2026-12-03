import type { LngLat } from '@/types/map.types'
import { distanceMeters } from './movement-interpolation'

/** A dot is redrawn once it has moved this far on screen. */
const STEP_PX = 0.5
const LOOKAHEAD_MS = 400
const MAX_SLEEP_MS = 500
const STILL_MPS = 0.01
const SETTLE_M = 0.05

export interface MarkerStep {
  position: LngLat
  move: boolean
  /** Milliseconds until the dot is next due a step, or `'done'` once it has stopped. */
  next: 'done' | number
}

/** Paces a moving dot by how far it travels on screen, so a slow or zoomed-out one is not redrawn every frame. */
export function markerStep(
  at: (time: number) => LngLat,
  now: number,
  drawn: LngLat | null,
  metersPerPixel: number,
): MarkerStep {
  const ahead = at(now + LOOKAHEAD_MS)
  const position = at(now)
  const stepM = STEP_PX * Math.max(metersPerPixel, 0)
  const offset = drawn ? distanceMeters(drawn, position) : Infinity
  const speed = (distanceMeters(position, ahead) / LOOKAHEAD_MS) * 1000

  if (speed < STILL_MPS) {
    const rest = drawn ? distanceMeters(drawn, ahead) : Infinity
    return { position: ahead, move: rest > SETTLE_M, next: 'done' }
  }

  const move = offset >= stepM
  const remaining = move ? stepM : stepM - offset
  return { position, move, next: Math.min((remaining / speed) * 1000, MAX_SLEEP_MS) }
}
