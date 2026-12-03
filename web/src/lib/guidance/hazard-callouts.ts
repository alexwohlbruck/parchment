// How hazards ahead show on the map: lights, stops and rail crossings as plain signs on
// the route, the other alertable kinds as bubbles, both clear of the next turn's.

import type { RouteHazardKind } from '@/types/directions.types'
import { palette } from '@/lib/color/palette'
import { isAlertable, isAtTurn } from './hazards'
import type { NavHazard, NavRoute } from './nav-route'

export type HazardTone = 'caution' | 'danger'

export interface HazardCallout {
  hazard: NavHazard
  tone: HazardTone
  /** Icon only: every bubble but the nearest. */
  compact: boolean
}

export const HAZARD_TONE_COLORS: Record<HazardTone, { background: string; foreground: string }> = {
  caution: { background: palette.amber[400], foreground: palette.amber[950] },
  danger: { background: palette.compass[500], foreground: '#ffffff' },
}

export const HAZARD_SIGN_KINDS = ['traffic_signals', 'rail_crossing', 'stop', 'give_way'] as const
export type HazardSignKind = (typeof HAZARD_SIGN_KINDS)[number]

const SIGNS = new Set<RouteHazardKind>(HAZARD_SIGN_KINDS)
const DANGER_KINDS = new Set<RouteHazardKind>(['ford', 'flood_prone', 'icy_bridge', 'low_clearance', 'tram_crossing'])
const MAX_CALLOUTS = 3
/** Bounds the DOM markers a long route's overview mounts. */
const MAX_ROUTE_CALLOUTS = 60
const MIN_RANGE_METERS = 250
const RANGE_SEC = 30
/** Nearer the next turn than this, a bubble would sit on the turn's. */
const TURN_CLEARANCE_METERS = 25
/** A sign this close to the turn is under the turn bubble's tail. */
export const SIGN_TURN_CLEARANCE_METERS = 12
/** A sign goes this far before the puck reaches it, so it never draws over the puck. */
export const SIGN_PASS_METERS = 5
/** Hazards closer together than this would stack into one blob; a sign wins over a bubble. */
const SPACING_METERS = 20

export function isHazardSign(kind: RouteHazardKind): kind is HazardSignKind {
  return SIGNS.has(kind)
}

export function hazardTone(kind: RouteHazardKind): HazardTone {
  return DANGER_KINDS.has(kind) ? 'danger' : 'caution'
}

/** Alertable hazards ahead of `s` that aren't signs, nearest first, within a speed-scaled range. */
export function hazardCallouts(route: NavRoute, s: number, speed: number, turnAt: number | null): HazardCallout[] {
  const range = Math.max(MIN_RANGE_METERS, speed * RANGE_SEC)
  const callouts: HazardCallout[] = []
  for (const hazard of bubbleHazards(route, s, turnAt)) {
    if (hazard.startDistance - s > range || callouts.length === MAX_CALLOUTS) break
    callouts.push({ hazard, tone: hazardTone(hazard.kind), compact: callouts.length > 0 })
  }
  return callouts
}

/** Every bubble along the rest of the route, icon only, for browsing it zoomed out. */
export function routeHazardCallouts(route: NavRoute, s: number, turnAt: number | null): HazardCallout[] {
  const callouts: HazardCallout[] = []
  for (const hazard of bubbleHazards(route, s, turnAt)) {
    if (callouts.length === MAX_ROUTE_CALLOUTS) break
    callouts.push({ hazard, tone: hazardTone(hazard.kind), compact: true })
  }
  return callouts
}

function* bubbleHazards(route: NavRoute, s: number, turnAt: number | null): Generator<NavHazard> {
  const signs = route.hazards.filter(h => isHazardSign(h.kind)).map(h => h.startDistance)
  let sign = 0
  let last = -Infinity
  for (const hazard of route.hazards) {
    const at = hazard.startDistance
    if (at < s) continue
    if (!isAlertable(hazard) || isHazardSign(hazard.kind) || isAtTurn(route, hazard)) continue
    if (turnAt != null && Math.abs(at - turnAt) < TURN_CLEARANCE_METERS) continue
    while (sign < signs.length && signs[sign] <= at - SPACING_METERS) sign++
    const nearSign = sign < signs.length && signs[sign] - at < SPACING_METERS
    if (at - last < SPACING_METERS || nearSign) continue
    last = at
    yield hazard
  }
}
