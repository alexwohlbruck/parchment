// Rich words for the prompts the announcer raises, where the route has more to
// say than the standard phrasing; null hands back to the standard phrasing.

import { maneuverKind } from '@/lib/directions/maneuver'
import type { Announcement } from '../announcements'
import { laneHint, type LanePlan } from '../lanes'
import type { NavRoute, NavStep } from '../nav-route'
import { announcementText, spokenDistance } from '../phrases'
import { travelModeAt } from '../guidance-display'
import { blocksTo } from './blocks'
import { chained, departure, richInstruction, type InstructionContext } from './rich-instruction'
import { dismountText, inline, voiceText } from './instruction-text'
import { dismountAt } from './dismount'
import type { RichInstruction, Side } from './instruction.types'
import type { Translate } from '@/lib/i18n/translate.types'

export interface RichSource {
  route: NavRoute
  /** The traveller's route distance and speed when the prompt is spoken. */
  from: number
  speed: number
  lanes: ReadonlyMap<number, LanePlan>
  /** The destination is the traveller's saved home. */
  home: boolean
  destinationSide?: Side | null
}

function instructionFor(source: RichSource, step: NavStep, then: NavStep | null | undefined) {
  const context: InstructionContext = { from: source.from, speed: source.speed, lanes: source.lanes.get(step.index), destinationSide: source.destinationSide }
  const first = richInstruction(source.route, step, context)
  if (!then) return first
  const next = richInstruction(source.route, then, { from: step.startDistance, speed: source.speed, lanes: source.lanes.get(then.index) })
  return chained(first, next, then.startDistance - step.startDistance, source.speed)
}

/** Actions at something the traveller can see, which places them as a landmark would. */
const SEEN = new Set<RichInstruction['action']['kind']>(['crosswalk', 'stairs', 'escalator', 'elevator', 'station', 'passage', 'ramp'])

/** A landmark already says where the action is, so a distance on top of it only repeats that. */
const placed = (instruction: RichInstruction) => !!instruction.anchor || SEEN.has(instruction.action.kind) || !!instruction.crossing?.first

const walking = (source: RichSource, step: NavStep) => travelModeAt(source.route, step.startDistance) === 'walking'

/** One distance per prompt: how far to push the bike is said only where the lead distance isn't. */
function ahead(source: RichSource, instruction: RichInstruction, step: NavStep, distance: number, metric: boolean, t: Translate): string {
  if (placed(instruction)) return voiceText(instruction, t, { distance: m => spokenDistance(m, metric, t) })
  const text = inline(voiceText(instruction, t))
  const blocks = walking(source, step) && blocksTo(source.route, step.startDistance - distance, step)
  if (blocks) return t('guidance.rich.inBlocks', { n: blocks, action: text })
  return t('guidance.voice.in', { distance: spokenDistance(distance, metric, t), action: text })
}

/** On foot, "Continue on Sterling Place for 6 blocks", or the distance where blocks can't be counted. */
function continueText(source: RichSource, step: NavStep, distance: number, metric: boolean, t: Translate): string | null {
  if (!walking(source, step)) return null
  const current = source.route.steps[step.index - 1]?.instruction
  const road = current?.streetName || current?.streetRef
  const blocks = blocksTo(source.route, step.startDistance - distance, step)
  if (blocks) return road ? t('guidance.rich.continueBlocks', { road, n: blocks }) : t('guidance.rich.continueBlocksUnnamed', { n: blocks })
  const length = spokenDistance(distance, metric, t)
  return road ? t('guidance.voice.continueOn', { road, distance: length }) : t('guidance.voice.continue', { distance: length })
}

export function richAnnouncementText(announcement: Announcement, source: RichSource, metric: boolean, t: Translate): string | null {
  switch (announcement.kind) {
    case 'maneuver': {
      const { phase, step, then, distance } = announcement
      if (phase === 'continue') return continueText(source, step, distance, metric, t)
      const instruction = instructionFor(source, step, then)
      if (phase !== 'now') return ahead(source, instruction, step, distance, metric, t)
      const text = voiceText(instruction, t, { lanes: false, distance: m => spokenDistance(m, metric, t) })
      return announcement.pedestrians ? t('guidance.voice.watchPedestrians', { action: text }) : text
    }
    case 'start': {
      const { step, then } = announcement
      const turns = step && maneuverKind(step.instruction) !== 'straight'
      const text = voiceText(turns ? instructionFor(source, step, null) : departure(source.route, step), t, { lanes: false, distance: m => spokenDistance(m, metric, t) })
      if (!then) return text
      const later = ahead(source, instructionFor(source, then, null), then, then.startDistance, metric, t)
      return t('guidance.voice.then', { action: text, next: inline(later) })
    }
    case 'hazard': {
      const { hazard } = announcement
      const dismount = hazard.kind === 'dismount' && dismountAt(source.route, hazard.startDistance - 1, hazard.startDistance + 1)
      return dismount ? dismountText(dismount, t, m => spokenDistance(m, metric, t)) : null
    }
    case 'arrived':
      return source.home ? voiceText({ action: { kind: 'arrive', side: announcement.side, home: true }, maneuver: 'arrive' }, t) : null
    case 'turn-around': {
      const heading = t(`guidance.voice.headings.${announcement.heading}`)
      return announcement.road
        ? t('guidance.rich.turnAroundAlong', { heading, road: announcement.road })
        : t('guidance.rich.turnAround', { heading })
    }
    default:
      return null
  }
}

/** The standard phrasing, with the lanes to use ahead of a turn. */
function standardText(announcement: Announcement, lanes: ReadonlyMap<number, LanePlan>, metric: boolean, t: Translate): string {
  const text = announcementText(announcement, metric, t)
  const plan = announcement.kind === 'maneuver' && announcement.phase !== 'now' ? lanes.get(announcement.step.index) : undefined
  const hint = plan && laneHint(plan)
  if (!hint) return text
  const which = t(`guidance.voice.lanes.${hint.side}${hint.count > 1 ? 'Many' : ''}`, { n: hint.count })
  return t('guidance.voice.useLanes', { lanes: which, action: text })
}

/** What to say: rich guidance for premium travellers where it has more to say, else the standard phrasing. */
export function speechFor(announcement: Announcement, source: RichSource, premium: boolean, metric: boolean, t: Translate): string {
  // An inferred sidewalk name can send riders back onto the street they
  // just left. Name the path reached by both turns, keeping both decisions.
  if (announcement.kind === 'maneuver' && announcement.phase === 'now' && announcement.then && !announcement.pedestrians) {
    const { step, then } = announcement
    const { route } = source
    const turn = maneuverKind(step.instruction)
    const a = step.startDistance, b = then.startDistance
    const road = then.instruction.streetName
    if (['cycling', 'biking'].includes(route.segments[step.segmentIndex]?.mode) && step.segmentIndex === then.segmentIndex &&
        (turn === 'left' || turn === 'right') && turn === maneuverKind(then.instruction) && b > a && b - a <= 25 &&
        step.instruction.streetNameSource === 'geometry' && road && !then.instruction.streetNameSource &&
        !step.instruction.destination && !then.instruction.destination && !step.crossing && !then.crossing &&
        !route.hazards.some(h => h.startDistance >= a - 1 && h.startDistance <= b + 2)) {
      const edges = route.edges.filter(e => e.startDistance < b + 2 && e.endDistance > a + 0.5)
      if (edges.length && edges.every(e => ['cycleway', 'path', 'footway'].includes(e.roadClass ?? '') &&
          !e.getOffBike && !e.passage && (!e.crossing || e.crossing === 'missing'))) {
        return t(`guidance.rich.pathTurns.${turn}`, { road })
      }
    }
  }
  return (premium && richAnnouncementText(announcement, source, metric, t)) || standardText(announcement, source.lanes, metric, t)
}
