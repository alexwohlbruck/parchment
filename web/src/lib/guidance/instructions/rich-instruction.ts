// Reads a route step into a structured instruction: what the traveller does,
// onto what, by which landmark and lane. Words come later, in instruction-text.

import { maneuverKind, type ManeuverKind } from '@/lib/directions/maneuver'
import { bearingAt, edgeAt, type NavEdge, type NavRoute, type NavStep, type StepCrossing } from '../nav-route'
import { stepRoad, travelModeAt, type RoadLabel } from '../guidance-display'
import { laneHint, type LanePlan } from '../lanes'
import { angleDelta } from '../spring'
import { cardinal } from '../turn-around'
import { CLIMB_LOOKAHEAD_METERS, verticalAt } from '../vertical'
import { passageInto } from '../walk-steps'
import { DISMOUNT_LEAD_METERS, TURN_HAZARD_METERS } from '../hazards'
import { landmarkAnchor } from './anchors'
import { dismountAt } from './dismount'
import type { Action, LaneAdvice, RichInstruction, Side } from './instruction.types'

export interface InstructionContext {
  /** The traveller's route distance: landmarks are counted from here. */
  from: number
  speed: number
  lanes?: LanePlan | null
  destinationSide?: Side | null
  home?: boolean
}

/** Just past the maneuver, where the road taken is read. */
const PAST_TURN_METERS = 8
const CROSSING_REACH_METERS = 20
/** How far ahead an unnamed path is named by where it leads, past its next maneuver. */
const LEADS_TO_METERS = 300
const ROUNDABOUT_PROBE_METERS = 10
const THROUGH_DEGREES = 25
/** A crossing this close before the destination is the one that reaches its side. */
const ARRIVAL_AFTER_CROSSING_METERS = 150
const IMMEDIATE_METERS = 40
const IMMEDIATE_SEC = 5

const MOTORWAYS = new Set(['motorway', 'trunk'])
const PATHS = new Set(['footway', 'path', 'pedestrian', 'cycleway'])
const CROSSINGS = new Set(['marked', 'unmarked', 'traffic_signals', 'uncontrolled'])
/** Unnamed road classes a walker or rider can be told to follow. */
const FOLLOWABLE = new Set(['path', 'pedestrian', 'cycleway', 'steps', 'track', 'crosswalk', 'railCrossing', 'footbridge', 'underpass', 'parkPath'])
const ON_FOOT = new Set(['walking', 'cycling', 'biking'])
const CYCLING = new Set(['cycling', 'biking'])
const MAJOR_ROADS = new Set(['trunk', 'primary', 'secondary', 'tertiary'])
/** A turn onto a named street is told as the turn, whatever it crosses on the way. */
const TURNING = new Set<ManeuverKind>(['left', 'right', 'sharp-left', 'sharp-right', 'uturn'])

function sideOf(kind: ManeuverKind): Side | null {
  if (kind.endsWith('left')) return 'left'
  if (kind.endsWith('right')) return 'right'
  return null
}

const roadClassAt = (route: NavRoute, s: number) => edgeAt(route, s)?.roadClass ?? ''

/**
 * The road the step leads onto. Where sidewalks and paths gain their street's
 * name, or names change along a step, this is the one place that reads them.
 */
export function targetRoad(route: NavRoute, step: NavStep): RoadLabel | undefined {
  const road = stepRoad(route, step, Math.min(route.length, step.startDistance + PAST_TURN_METERS))
  if (road.kind === 'named') return road
  return FOLLOWABLE.has(road.key) ? road : undefined
}

function sameRoad(route: NavRoute, step: NavStep): boolean {
  const name = step.instruction.streetName || step.instruction.streetRef
  const before = route.steps[step.index - 1]?.instruction
  return !!name && !!before && (before.streetName || before.streetRef) === name
}

function roundaboutAction(route: NavRoute, step: NavStep): Action {
  const entry = step.startDistance
  const exit = step.instruction.distance > 0 ? entry + step.instruction.distance : route.steps[step.index + 1]?.startDistance
  const through = exit != null && exit + ROUNDABOUT_PROBE_METERS < route.length
    && Math.abs(angleDelta(bearingAt(route, entry - ROUNDABOUT_PROBE_METERS), bearingAt(route, exit + ROUNDABOUT_PROBE_METERS))) <= THROUGH_DEGREES
  return { kind: 'roundabout', exit: step.instruction.exitNumber ?? null, through }
}

/** On foot or by bike: the path's own shape, when it's stairs, a footbridge or a crossing. */
function pathAction(route: NavRoute, step: NavStep, kind: ManeuverKind, mode: string): Action | null {
  if (step.ramp) return { kind: 'ramp', ...step.ramp }
  const side = kind === 'uturn' ? null : sideOf(kind)
  const climb = verticalAt(route, step.startDistance, step.startDistance + CLIMB_LOOKAHEAD_METERS)
  if (climb) {
    const { via, start: _start, end: _end, indoor: _indoor, ...change } = climb
    return via === 'stairs' ? { kind: 'stairs', side, ...change } : { kind: via, ...change }
  }
  const past = edgeAt(route, step.startDistance + PAST_TURN_METERS)
  // Setting off already inside, there's nothing to enter.
  const start = route.segments[step.segmentIndex]?.startDistance ?? 0
  const passage = passageInto(edgeAt(route, Math.max(start, step.startDistance - PAST_TURN_METERS)), past)
  if (passage) return { kind: 'passage', passage }
  if (past?.roadEnvironment === 'bridge' && PATHS.has(past.roadClass ?? '')) return { kind: 'footbridge' }
  // Walking steps already know their crossing; only a straight one is the crossing itself.
  if (mode === 'walking') {
    // A fork whose branch is a crosswalk is the crossing.
    if (!step.crossing || (kind !== 'straight' && kind !== 'keep-left' && kind !== 'keep-right')) return null
    const { first: _first, ...crossing } = step.crossing
    return { kind: 'crosswalk', ...crossing }
  }
  // Roads carry the crossing tag of junctions they pass through; only a crossing path is one to cross.
  const crossing = route.edges.find(
    e => e.startDistance >= step.startDistance - 1 && e.startDistance <= step.startDistance + CROSSING_REACH_METERS
      && PATHS.has(e.roadClass ?? '') && CROSSINGS.has(e.crossing?.toLowerCase() ?? ''),
  )
  if (!crossing) return null
  const onto = step.instruction.streetName || step.instruction.streetRef
  if (onto && (TURNING.has(kind) || crossing.startDistance > step.startDistance + PAST_TURN_METERS)) return null
  const signals = crossing.crossing!.toLowerCase() === 'traffic_signals'
  return { kind: 'crosswalk', signals, light: signals, ...(crossing.crossingName && { road: crossing.crossingName }) }
}

/** The road taken; a path that only carries a crossing's tag isn't the crosswalk itself. */
function walkedRoad(route: NavRoute, step: NavStep): RoadLabel | undefined {
  const target = targetRoad(route, step)
  return target?.kind === 'generic' && target.key === 'crosswalk' && !step.crossing ? { kind: 'generic', key: 'path' } : target
}

const plainCrossing = (c: StepCrossing) => !c.unmarked && !c.island && !c.button && !c.diagonal && !c.then && !c.at

const stepName = (step: NavStep) => step.instruction.streetName || step.instruction.streetRef || ''

/**
 * The first name ahead of `from`, other than `except`, through the next
 * maneuver or some way further: a street crossed, a park entered, a road taken.
 */
function nameAhead(route: NavRoute, from: number, except = ''): string | undefined {
  const next = route.steps.find(s => s.startDistance > from + PAST_TURN_METERS)
  const until = Math.max(next?.startDistance ?? 0, from + LEADS_TO_METERS)
  const inPark = edgeAt(route, from + PAST_TURN_METERS)?.parkName
  const named = (name: string | undefined): name is string => !!name && name !== except
  const edgeName = (e: NavEdge) => [PATHS.has(e.roadClass ?? '') ? e.crossingName : undefined, e.parkName !== inPark ? e.parkName : undefined].find(named)
  const edge = route.edges.find(e => e.startDistance > from && e.startDistance <= until && edgeName(e))
  const step = route.steps.find(s => s.startDistance > from + PAST_TURN_METERS && s.startDistance <= until && named(stepName(s)))
  if (edge && (!step || edge.startDistance <= step.startDistance)) return edgeName(edge)
  return step && stepName(step)
}

/** The park a walker steps into at the maneuver. */
function enteredPark(route: NavRoute, step: NavStep): RichInstruction['park'] | undefined {
  const after = edgeAt(route, step.startDistance + PAST_TURN_METERS)
  if (!after?.inPark || edgeAt(route, step.startDistance - PAST_TURN_METERS)?.inPark) return undefined
  return after.parkName ? { name: after.parkName } : {}
}

/** The plaza a walker sets off across at `s`, named as the router names the way through it. */
function plazaAt(route: NavRoute, s: number, name?: string): RichInstruction['plaza'] | undefined {
  if (!edgeAt(route, s + PAST_TURN_METERS)?.plaza || (s > 0 && edgeAt(route, s - PAST_TURN_METERS)?.plaza)) return undefined
  return name ? { name } : {}
}

const nearSide = (route: NavRoute): Side => route.drivingSide
const farSide = (route: NavRoute): Side => (route.drivingSide === 'left' ? 'right' : 'left')

/** Leaving a protected lane on the near side of a major road, a turn across it is made in two crossings. */
function twoStage(route: NavRoute, step: NavStep, kind: ManeuverKind): boolean {
  const far = farSide(route)
  if (kind !== far && kind !== `sharp-${far}`) return false
  const before = edgeAt(route, step.startDistance - PAST_TURN_METERS)
  return before?.cycleway === 'track' && before.cyclewaySide === nearSide(route) && MAJOR_ROADS.has(before.roadClass ?? '')
}

/** The far side, where the road taken has its bike lane there and the rider isn't already in it. */
function farBikeLane(route: NavRoute, step: NavStep): Side | undefined {
  const far = farSide(route)
  const after = edgeAt(route, step.startDistance + PAST_TURN_METERS)
  const before = edgeAt(route, step.startDistance - PAST_TURN_METERS)
  return after?.cyclewaySide === far && before?.cyclewaySide !== far ? far : undefined
}

/** Lanes turn both ways and none goes on: the road ends at the junction. */
function endsAhead(plan: LanePlan): boolean {
  const arrows = new Set(plan.lanes.flatMap(l => l.arrows))
  return !arrows.has('through') && [...arrows].some(a => a.endsWith('left')) && [...arrows].some(a => a.endsWith('right'))
}

function isExit(route: NavRoute, step: NavStep, mode: string): boolean {
  if (mode !== 'driving') return false
  if (step.instruction.exitRef) return true
  const before = roadClassAt(route, step.startDistance - PAST_TURN_METERS)
  return MOTORWAYS.has(before) && roadClassAt(route, step.startDistance + PAST_TURN_METERS).endsWith('_link')
}

function action(route: NavRoute, step: NavStep, kind: ManeuverKind, context: InstructionContext): Action {
  const mode = travelModeAt(route, step.startDistance)
  const side = sideOf(kind)
  if (kind === 'arrive') return { kind: 'arrive', side: context.destinationSide ?? null, home: !!context.home }
  if (kind === 'roundabout') return roundaboutAction(route, step)
  if (step.station) return { kind: 'station', ...step.station }
  if (CYCLING.has(mode) && twoStage(route, step, kind)) return { kind: 'two-stage', side: farSide(route) }
  if (ON_FOOT.has(mode)) {
    const onPath = pathAction(route, step, kind, mode)
    if (onPath) return onPath
  }
  if ((kind === 'keep-left' || kind === 'keep-right' || kind === 'slight-left' || kind === 'slight-right') && side && isExit(route, step, mode)) {
    return { kind: 'exit', side, ...(step.instruction.exitRef && { number: step.instruction.exitRef }) }
  }
  if (kind === 'keep-left' || kind === 'keep-right') return sameRoad(route, step) ? { kind: 'stay', maneuver: kind } : { kind: 'fork', side: side! }
  if ((kind === 'left' || kind === 'right') && context.lanes && endsAhead(context.lanes)) return { kind: 'end-of-road', side: kind }
  if (kind === 'straight' && sameRoad(route, step)) return { kind: 'stay', maneuver: kind }
  return { kind: 'turn', maneuver: kind }
}

/** The lanes to be in, when not every lane will do. */
export function laneAdvice(plan: LanePlan): LaneAdvice | undefined {
  const hint = laneHint(plan)
  if (!hint) return undefined
  if (hint.count > 1) return { kind: 'lanes', side: hint.side, count: hint.count }
  const index = plan.lanes.findIndex(l => l.valid)
  const fromLeft = index + 1
  const fromRight = plan.lanes.length - index
  if (fromLeft === fromRight) return { kind: 'lanes', side: 'middle', count: 1 }
  return fromLeft < fromRight ? { kind: 'lane', from: 'left', ordinal: fromLeft } : { kind: 'lane', from: 'right', ordinal: fromRight }
}

export function richInstruction(route: NavRoute, step: NavStep, context: InstructionContext): RichInstruction {
  const maneuver = maneuverKind(step.instruction)
  const instruction: RichInstruction = { action: action(route, step, maneuver, context), maneuver }
  if (maneuver === 'arrive' || instruction.action.kind === 'station') return instruction
  const onFoot = ON_FOOT.has(travelModeAt(route, step.startDistance))
  const target = walkedRoad(route, step)
  if (target) instruction.target = target
  const park = target?.kind !== 'named' && onFoot ? enteredPark(route, step) : undefined
  if (park) instruction.park = park
  const plaza = onFoot ? plazaAt(route, step.startDistance, stepName(step)) : undefined
  if (plaza) instruction.plaza = plaza
  if (step.crossing && instruction.action.kind !== 'crosswalk') {
    instruction.crossing = step.crossing
    if (target?.kind !== 'named') delete instruction.target
  }
  if (CYCLING.has(travelModeAt(route, step.startDistance))) {
    const bikeLane = farBikeLane(route, step)
    if (bikeLane) instruction.bikeLane = bikeLane
    const says = step.index > 0 && instruction.action.kind !== 'stairs'
    const next = route.steps[step.index + 1]?.startDistance ?? Infinity
    const to = Math.min(step.startDistance + TURN_HAZARD_METERS, next - DISMOUNT_LEAD_METERS - 0.01)
    const dismount = says && dismountAt(route, step.startDistance - DISMOUNT_LEAD_METERS, to)
    if (dismount) instruction.dismount = dismount
  }
  if (step.instruction.destination) instruction.toward = step.instruction.destination
  const arrival = route.steps[step.index + 1]
  if (instruction.action.kind === 'crosswalk' && context.destinationSide && arrival && maneuverKind(arrival.instruction) === 'arrive'
    && arrival.startDistance - step.startDistance <= ARRIVAL_AFTER_CROSSING_METERS) instruction.arrival = context.destinationSide
  if (plaza) {
    const leadsTo = nameAhead(route, step.startDistance, plaza.name)
    if (leadsTo) instruction.leadsTo = leadsTo
  } else if (onFoot && !instruction.crossing && instruction.target?.kind !== 'named' && instruction.action.kind !== 'crosswalk') {
    const leadsTo = nameAhead(route, step.startDistance)
    if (leadsTo) instruction.leadsTo = leadsTo
  }
  const anchor = landmarkAnchor(route, step, context.from, context.speed, travelModeAt(route, step.startDistance))
  const saysLight = instruction.action.kind === 'crosswalk' && instruction.action.signals
  if (anchor && !(saysLight && anchor.kind === 'traffic_signals')) instruction.anchor = anchor
  if (anchor?.corner && instruction.crossing?.first) {
    // A plain crosswalk is the light's "after"; one with an island or a button keeps its own words.
    if (plainCrossing(instruction.crossing)) delete instruction.crossing
    else delete instruction.anchor
  }
  const lanes = context.lanes && laneAdvice(context.lanes)
  if (lanes) instruction.lanes = lanes
  return instruction
}

/** How the route sets off: the heading, and the road it follows. */
export function departure(route: NavRoute, step: NavStep | null): RichInstruction {
  const mode = travelModeAt(route, 0)
  const instruction: RichInstruction = {
    action: { kind: 'depart', heading: cardinal(bearingAt(route, 0)), along: ON_FOOT.has(mode) },
    maneuver: 'straight',
  }
  const target = step ? walkedRoad(route, step) : undefined
  if (target) instruction.target = target
  const plaza = ON_FOOT.has(mode) ? plazaAt(route, 0, step ? stepName(step) : undefined) : undefined
  if (plaza) instruction.plaza = plaza
  const leadsTo = ON_FOOT.has(mode) ? nameAhead(route, 0, plaza?.name ?? (target?.kind === 'named' ? target.name : '')) : undefined
  if (leadsTo) instruction.leadsTo = leadsTo
  return instruction
}

/** `first` followed by `next`, which comes `gap` metres later. */
export function chained(first: RichInstruction, next: RichInstruction, gap: number, speed: number): RichInstruction {
  const immediately = gap <= IMMEDIATE_METERS || (speed > 0.5 && gap / speed <= IMMEDIATE_SEC)
  const { anchor: _anchor, lanes: _lanes, then: _then, crossing: _crossing, bikeLane: _bikeLane, dismount: _dismount, ...bare } = next
  return { ...first, then: { instruction: bare, immediately } }
}
