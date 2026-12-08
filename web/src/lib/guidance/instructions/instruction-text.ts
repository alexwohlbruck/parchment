// Words for a structured instruction: the full spoken form, and the short
// banner forms. `t` is the app's i18n function, passed in to stay testable.

import { maneuverKind, type ManeuverKind } from '@/lib/directions/maneuver'
import type { RouteInstruction } from '@/types/directions.types'
import type { RoadLabel } from '../guidance-display'
import type { CrossingWay } from '../nav-route'
import { STATION_STEP_TYPES } from '../station-steps'
import type { Action, Anchor, Dismount, LaneAdvice, RichInstruction } from './instruction.types'
import type { Translate } from '@/lib/i18n/translate.types'

/** A distance in words, as "250 feet". */
export type DistanceFn = (meters: number) => string

const K = 'guidance.rich'
const MAX_ORDINAL = 8
const SAY_PUSH_DISTANCE_METERS = 30
const ONTO = new Set<Action['kind']>(['turn', 'end-of-road', 'fork', 'roundabout', 'two-stage'])
/** Turns told as turns into a plaza; anything gentler just crosses it. */
const TURNS_INTO_PLAZA = new Set<ManeuverKind>(['left', 'right', 'sharp-left', 'sharp-right', 'uturn'])
const CROSSES_PLAZA = new Set<Action['kind']>(['turn', 'stay', 'fork', 'depart'])
/** Actions the banner names over the road they lead onto. */
const OWN_TITLE = new Set<Action['kind']>(['crosswalk', 'station'])
const SIGNPOSTED = new Set<Action['kind']>(['fork', 'stay', 'exit'])
const TURNS = new Set<ManeuverKind>(['left', 'right', 'slight-left', 'slight-right', 'sharp-left', 'sharp-right', 'uturn'])

/** An action read mid-sentence: "In 500 feet, turn right". */
export function inline(text: string): string {
  return text.charAt(0).toLowerCase() + text.slice(1)
}

/** "second", or in Spanish "segundo"/"segunda" by the noun's gender. */
function ordinal(n: number, gender: 'm' | 'f', t: Translate): string | null {
  return n >= 1 && n <= MAX_ORDINAL ? t(`${K}.ordinals.${gender}.${n}`) : null
}

function roadText(road: RoadLabel, t: Translate): string {
  return road.kind === 'named' ? road.name : t(`${K}.roads.${road.key}`)
}

/** `bare` inside a turn, where the corner already says which crosswalk. */
function crossingText(crossing: CrossingWay & { road?: string; signals: boolean }, t: Translate, bare = false): string {
  const { road } = crossing
  const way = (key: string, named: Record<string, unknown> = {}) => t(`${K}.crossings.${key}${road ? 'Road' : ''}`, { road, ...named })
  if (crossing.diagonal) return t(`${K}.crossings.diagonal`)
  if (crossing.button) return way('button')
  if (crossing.island) return way(crossing.signals ? 'median' : 'island')
  if (crossing.unmarked) return bare && road ? t(`${K}.crossings.carefully`, { road }) : way('unmarked')
  if (crossing.then && road) return t(`${K}.crossings.then`, { road, next: crossing.then })
  if (crossing.at) return way(crossing.light ? 'atLight' : 'at', { street: crossing.at })
  if (bare && road && !crossing.light) return t(`${K}.crossings.bare`, { road })
  const key = crossing.light ? 'crosswalkSignals' : 'crosswalk'
  return road ? t(`${K}.${key}Road`, { road }) : t(`${K}.${key}`)
}

type Climb = Extract<Action, { kind: 'stairs' | 'escalator' | 'elevator' }>

/** "Take the stairs up on your left", "Take the escalator down to the platform", "Take the elevator to level 2". */
function climbText(action: Climb, t: Translate): string {
  const { direction, level, to } = action
  const destination = to ?? (level != null ? 'level' : null)
  const way = action.kind === 'elevator' && destination === 'level' ? undefined : direction
  const side = destination ? 'ahead' : action.kind === 'stairs' ? action.side ?? 'ahead' : 'ahead'
  const text = action.kind === 'stairs'
    ? t(way ? `${K}.stairs.${way}.${side}` : `${K}.stairs.${side}`)
    : t(`${K}.${action.kind}.${way ?? 'ahead'}`)
  return destination ? t(`${K}.floorTo.${destination}`, { action: text, level }) : text
}

function stationText(action: Extract<Action, { kind: 'station' }>, t: Translate): string {
  const key = `${K}.station.${action.exit ? 'exit' : 'enter'}`
  if (action.ref) return t(action.name ? `${key}.refName` : `${key}.ref`, { ref: action.ref, name: action.name })
  return action.name ? t(`${key}.name`, { name: action.name }) : t(`${key}.plain`)
}

function baseAction(action: Action, maneuver: ManeuverKind, t: Translate): string {
  switch (action.kind) {
    case 'turn':
    case 'stay':
      return t(`guidance.voice.maneuvers.${maneuver}`)
    case 'fork':
      return t(`${K}.fork.${action.side}`)
    case 'end-of-road':
      return t(`${K}.endOfRoad.${action.side}`)
    case 'exit':
      return action.number ? t(`${K}.exitNumber`, { number: action.number }) : t(`${K}.exit.${action.side}`)
    case 'roundabout': {
      if (action.through) return t(`${K}.roundaboutThrough`)
      if (action.exit == null) return t('guidance.voice.maneuvers.roundabout')
      const nth = ordinal(action.exit, 'f', t)
      return nth ? t(`${K}.roundabout`, { ordinal: nth }) : t(`${K}.roundaboutExit`, { exit: action.exit })
    }
    case 'stairs':
    case 'escalator':
    case 'elevator':
      return climbText(action, t)
    case 'station':
      return stationText(action, t)
    case 'footbridge':
      return t(`${K}.footbridge`)
    case 'ramp':
      return t(`${K}.ramp.${action.bridge ? 'bridge' : action.direction ?? 'ahead'}`)
    case 'passage':
      return maneuver === 'straight'
        ? t(`${K}.passage.${action.passage}`)
        : t(`${K}.intoPassage.${action.passage}`, { action: t(`guidance.voice.maneuvers.${maneuver}`) })
    case 'two-stage':
      return t(`${K}.twoStage.${action.side}`)
    case 'crosswalk':
      return crossingText(action, t)
    case 'arrive':
      if (action.home) return t(action.side ? `${K}.homeSide.${action.side}` : `${K}.home`)
      return action.side ? t(`guidance.voice.arrivedSide.${action.side}`) : t('guidance.voice.arrived')
    case 'depart':
      return t(`guidance.voice.head`, { heading: t(`guidance.voice.headings.${action.heading}`) })
  }
}

/** "Walk your bike through the plaza for 250 feet", "Carry your bike up the stairs". */
export function dismountText(dismount: Dismount, t: Translate, distance?: DistanceFn): string {
  if (dismount.place === 'stairs') return t(`${K}.dismount.carry.${dismount.direction ?? 'any'}`)
  const place = t(`${K}.dismount.places.${dismount.place}`)
  return distance && dismount.meters >= SAY_PUSH_DISTANCE_METERS
    ? t(`${K}.dismount.walkFor`, { place, distance: distance(dismount.meters) })
    : t(`${K}.dismount.walk`, { place })
}

/** The instruction itself, with its road, signs and the street crossed on the way: "Take exit 12 toward Brooklyn". */
export function actionText(instruction: RichInstruction, t: Translate, distance?: DistanceFn): string {
  const { bikeLane, dismount, arrival } = instruction
  let text = crossedText(instruction, t)
  if (bikeLane) text = t(`${K}.bikeLane.${bikeLane}`, { action: text })
  if (dismount) text = t('guidance.voice.then', { action: text, next: inline(dismountText(dismount, t, distance)) })
  return arrival ? t(`${K}.thenArrive.${arrival}`, { action: text }) : text
}

function crossedText(instruction: RichInstruction, t: Translate): string {
  const { crossing, target } = instruction
  if (!crossing) return maneuverText(instruction, t)
  const cross = crossingText(crossing, t, true)
  if (!crossing.first) return t(`${K}.crossAfter`, { action: maneuverText(instruction, t), crossing: inline(cross) })
  const road = target?.kind === 'named' ? target.name : null
  // Crossed the street it then heads back along: doubling back to cross at the corner.
  const text = instruction.maneuver === 'uturn' && !crossing.road
    ? road ? t(`${K}.headBack`, { road }) : t(`${K}.headBackUnnamed`)
    : road && road === crossing.road
      ? t(`${K}.ontoIt`, { action: maneuverText({ ...instruction, target: undefined }, t) })
      : maneuverText(instruction, t)
  return t(`${K}.crossFirst`, { crossing: cross, action: inline(text) })
}

/** A step in the router's words, or in ours where merging steps left it none. */
export function stepText(instruction: RouteInstruction, t: Translate): string {
  if (instruction.text) return instruction.text
  if (STATION_STEP_TYPES.has(instruction.type)) return t(`guidance.voice.maneuvers.${instruction.type}`)
  const action = t(`guidance.voice.maneuvers.${maneuverKind(instruction)}`)
  const road = instruction.streetName || instruction.streetRef
  return road ? t('guidance.voice.onto', { action, road }) : action
}

/** What the banner leads with: the road taken, else the maneuver in words. */
export function bannerTitle(instruction: RichInstruction, t: Translate): string {
  const { target, action } = instruction
  return target?.kind === 'named' && !OWN_TITLE.has(action.kind) ? target.name : maneuverText(instruction, t)
}

/** What the banner names under the distance: the destination on arrival, else the road or the maneuver. */
export function bannerRoad(
  step: RouteInstruction,
  kind: ManeuverKind,
  rich: RichInstruction | null | undefined,
  destination: string | null,
  t: Translate,
): string {
  if (kind === 'arrive') return destination || t('guidance.banner.arrive')
  if (rich) return bannerTitle(rich, t)
  return step.streetName || step.streetRef || stepText(step, t)
}

/** What the banner says in place of a maneuver while there is none to give. */
export function bannerHeadline(status: string, offRoute: boolean, t: Translate): string | null {
  if (status === 'arrived') return t('guidance.banner.arrived')
  if (status === 'away') return t('guidance.banner.away')
  if (status === 'rerouting') return t('guidance.banner.rerouting')
  return offRoute ? t('guidance.banner.offRoute') : null
}

/** "Cross Foley Square", "Turn left across the plaza", "Head south across Foley Square toward Duane Street". */
function plazaText(instruction: RichInstruction, plaza: { name?: string }, t: Translate): string {
  const { action, maneuver, leadsTo } = instruction
  const named = plaza.name ? '' : 'Unnamed'
  const text = action.kind === 'depart'
    ? t(`${K}.headAcrossPlaza${named}`, { heading: t(`guidance.voice.headings.${action.heading}`), plaza: plaza.name })
    : TURNS_INTO_PLAZA.has(maneuver)
      ? t(`${K}.acrossPlaza${named}`, { action: t(`guidance.voice.maneuvers.${maneuver}`), plaza: plaza.name })
      : t(`${K}.crossPlaza${named}`, { plaza: plaza.name })
  return leadsTo ? t(`${K}.toward`, { action: text, destination: leadsTo }) : text
}

/** A walker's corner light, said within the turn: "Turn right before the light onto Rogers Avenue". */
const saysCorner = ({ anchor, action, plaza, park }: RichInstruction) => !!anchor?.corner && action.kind === 'turn' && !plaza && !park

function maneuverText(instruction: RichInstruction, t: Translate): string {
  const { action, maneuver, target, toward, leadsTo } = instruction
  if (instruction.plaza && CROSSES_PLAZA.has(action.kind)) return plazaText(instruction, instruction.plaza, t)
  const road = target && roadText(target, t)
  if (action.kind === 'depart' && action.along && leadsTo) {
    return road ? t(`${K}.headAlongToward`, { road, destination: leadsTo }) : t(`${K}.headToward`, { destination: leadsTo })
  }
  if (action.kind === 'depart' && road) {
    const heading = t(`guidance.voice.headings.${action.heading}`)
    return t(action.along ? `${K}.headAlong` : 'guidance.voice.headOn', { heading, road })
  }
  if (instruction.park && action.kind === 'turn') {
    const park = instruction.park.name
    if (maneuver === 'straight') return park ? t(`${K}.enterPark`, { park }) : t(`${K}.enterParkUnnamed`)
    const base = baseAction(action, maneuver, t)
    return park ? t(`${K}.intoPark`, { action: base, park }) : t(`${K}.intoParkUnnamed`, { action: base })
  }
  if (action.kind === 'turn' && maneuver === 'straight' && target?.kind === 'generic') {
    return leadsTo ? t(`${K}.followPathToward`, { destination: leadsTo }) : t(`${K}.followPath`)
  }
  if (action.kind === 'fork' && leadsTo && !toward) return t(`${K}.forkToward.${action.side}`, { destination: leadsTo })
  if (action.kind === 'stay' && road) return t(`${K}.stay`, { action: baseAction(action, maneuver, t), road })
  if (toward && SIGNPOSTED.has(action.kind)) {
    if (action.kind === 'exit') return t(`${K}.toward`, { action: baseAction(action, maneuver, t), destination: toward })
    return t(`${K}.followSigns`, { action: t(`guidance.voice.maneuvers.${maneuver}`), destination: toward })
  }
  if (maneuver === 'board' && target?.kind === 'named') return t('guidance.voice.maneuvers.boardAt', { stop: target.name })
  const corner = saysCorner(instruction) && instruction.anchor!.relation
  const base = corner ? t(`${K}.cornerLight.${corner}`, { action: baseAction(action, maneuver, t) }) : baseAction(action, maneuver, t)
  const onto = road && ONTO.has(action.kind) && !(action.kind === 'roundabout' && action.through)
  if (onto && leadsTo && target.kind === 'generic') return t(`${K}.ontoToward`, { action: base, road, destination: leadsTo })
  if (onto) return t('guidance.voice.onto', { action: base, road })
  const destination = toward ?? leadsTo
  return destination && action.kind === 'turn' ? t(`${K}.toward`, { action: base, destination }) : base
}

function lanesText(lanes: LaneAdvice, t: Translate): string {
  if (lanes.kind === 'lane') {
    return lanes.ordinal === 1 ? t(`${K}.lanes.edge.${lanes.from}`) : t(`${K}.lanes.nth.${lanes.from}`, { ordinal: ordinal(lanes.ordinal, 'm', t) })
  }
  if (lanes.side === 'middle') return t(lanes.count > 1 ? `${K}.lanes.middleMany` : `${K}.lanes.middle`, { n: lanes.count })
  return t(lanes.count === 2 ? `${K}.lanes.either.${lanes.side}` : `${K}.lanes.any.${lanes.side}`, { n: lanes.count })
}

/** The action as an infinitive, for "Use the right lane to turn right". */
function infinitive(instruction: RichInstruction, t: Translate): string | null {
  const { action, maneuver, target } = instruction
  if (!['turn', 'fork', 'end-of-road', 'stay', 'exit'].includes(action.kind) || maneuver === 'arrive') return null
  if (instruction.plaza) return inline(plazaText({ ...instruction, leadsTo: undefined }, instruction.plaza, t))
  const base = t(action.kind === 'exit' ? `${K}.infinitive.exit` : `${K}.infinitive.${maneuver}`)
  return target && ONTO.has(action.kind) ? t('guidance.voice.onto', { action: base, road: roadText(target, t) }) : base
}

/** The landmark on its own, as the banner shows it: "At the second light". */
export function anchorText(anchor: Anchor, t: Translate): string {
  if (anchor.relation !== 'past' && anchor.kind === 'traffic_signals' && (anchor.ordinal ?? 1) > 1) {
    return t(`${K}.anchors.${anchor.relation}Ordinal`, { ordinal: ordinal(anchor.ordinal!, 'm', t) })
  }
  return t(`${K}.anchors.${anchor.relation}.${anchor.kind}`)
}

export interface VoiceOptions {
  /** Lane advice is for the approach; at the turn it's too late. */
  lanes?: boolean
  /** Words a distance, for how far to push a bike; without it, the distance goes unsaid. */
  distance?: DistanceFn
}

/** The full spoken instruction: landmark, lanes, action, and what follows. */
export function voiceText(instruction: RichInstruction, t: Translate, { lanes = true, distance }: VoiceOptions = {}): string {
  const verb = lanes && instruction.lanes ? infinitive(instruction, t) : null
  let text = verb ? t(`${K}.useLanes`, { lanes: lanesText(instruction.lanes!, t), action: verb }) : actionText(instruction, t, distance)
  const { anchor, then } = instruction
  if (anchor && !saysCorner(instruction)) {
    if (anchor.relation === 'past') text = t(`${K}.past`, { action: inline(text) })
    else if (anchor.kind === 'overpass') text = t(`${K}.underOverpass`, { action: inline(text) })
    else text = t(`${K}.anchored`, { anchor: anchorText(anchor, t), action: inline(text) })
  }
  if (!then) return text
  const next = inline(actionText(then.instruction, t))
  const decides = ['fork', 'stay', 'exit'].includes(then.instruction.action.kind)
  if (then.immediately && decides && TURNS.has(instruction.maneuver) && instruction.action.kind === 'turn' && !anchor) {
    return t(`${K}.afterTurning.${instruction.maneuver}`, { action: next })
  }
  return t(then.immediately ? `${K}.thenImmediately` : 'guidance.voice.then', { action: text, next })
}

/** The banner's second line: the street crossed, the landmark, else the exit or where the signs point. */
export function bannerCue(instruction: RichInstruction, t: Translate): string | null {
  const { action, toward } = instruction
  if (instruction.anchor?.corner) return anchorText(instruction.anchor, t)
  if (instruction.crossing) return crossingText(instruction.crossing, t, true)
  if (action.kind === 'two-stage') return t(`${K}.cues.twoStage`)
  if (instruction.anchor) return anchorText(instruction.anchor, t)
  if (instruction.bikeLane) return t(`${K}.cues.bikeLane.${instruction.bikeLane}`)
  if (instruction.dismount) return t(`${K}.cues.dismount`)
  if (action.kind === 'exit' && action.number) return toward ? t(`${K}.cues.exitToward`, { number: action.number, destination: toward }) : t(`${K}.cues.exit`, { number: action.number })
  if (action.kind === 'roundabout' && action.exit != null && !action.through) return t(`${K}.cues.roundaboutExit`, { exit: action.exit })
  return toward ? t(`${K}.cues.toward`, { destination: toward }) : null
}
