import type { DepartureReachability } from '@/lib/transit/transit-reachability'
import { formatClockCompact } from '@/lib/directions/trip-display'
import type { Translate } from '@/lib/i18n/translate.types'
import {
  minutes,
  type AdviceKind,
  type AdviceState,
  type Crossover,
  type Race,
  type TripAdvice,
} from '@/lib/directions/trip-advice'

const clock = (msValue: number) => formatClockCompact(new Date(msValue))

export function crossoverText(c: Crossover, t: Translate): string {
  return t('directions.advice.crossover', {
    mode: t(`directions.advice.modes.${c.mode}`),
    time: clock(c.atMs),
  })
}

export interface HintWord {
  word: string
  tone: string
}

/** The trip page has the walk-vs-train race and the departure board; a result card has neither. */
export type AdviceSurface = 'header' | 'card'

/** One line of advice: a word to act on, if any, then the plain facts behind it. */
export interface AdviceStatus {
  kind: AdviceKind | null
  word: string | null
  tone: string
  details: string[]
}

const spareText = (r: Race, t: Translate, surface: AdviceSurface) => {
  const s = (k: string, named?: Record<string, unknown>) => t(`directions.advice.status.${k}`, named)
  if (r.spareMs < 0) {
    const short = Math.max(1, Math.ceil(minutes(-r.spareMs)))
    return surface === 'header' && r.runFactor ? s('shortWalking', { minutes: short }) : s('short', { minutes: short })
  }
  const spare = Math.floor(minutes(r.spareMs))
  return spare < 1 ? s('spareNone') : s('spare', { minutes: spare })
}

function stateWord(state: AdviceState, nowMs: number, t: Translate): string | null {
  const s = (k: string, named?: Record<string, unknown>) => t(`directions.advice.status.${k}`, named)
  switch (state.kind) {
    case 'by': {
      if (state.future) return s('leaveAt', { time: clock(state.leaveByMs) })
      const inMin = Math.floor(minutes(state.leaveByMs - nowMs))
      return inMin < 1 ? t('directions.advice.short.leave') : s('leaveIn', { minutes: inMin })
    }
    case 'frequent':
      return s('every', { minutes: state.everyMin })
    case 'missed':
      return t(`directions.advice.short.${state.left ? 'missed' : 'tooFar'}`)
    case 'gone':
      return s('gone')
    default:
      return t(`directions.advice.short.${state.kind}`)
  }
}

function stateDetails(state: AdviceState, t: Translate, surface: AdviceSurface): string[] {
  const s = (k: string, named?: Record<string, unknown>) => t(`directions.advice.status.${k}`, named)
  const next = (laterMin?: number) => (laterMin ? [s('next', { minutes: laterMin })] : [])
  const header = surface === 'header'
  switch (state.kind) {
    case 'leave':
      return [...(header ? [spareText(state.race, t, surface)] : []), ...next(state.nextLaterMin)]
    case 'hurry':
    case 'run':
      return [header ? spareText(state.race, t, surface) : clock(state.race.departAtMs), ...next(state.next?.laterMin)]
    case 'missed':
      return header ? [s('nextAt', { time: clock(state.departAtMs) })] : [s('finding')]
    case 'gone':
      return [s('finding')]
    default:
      return []
  }
}

/**
 * What to do, as one line. Calm states read as a plain countdown; only the
 * states that ask the rider to act take a colour. A result card also carries
 * a tight change, which the trip page shows on the change itself.
 */
export function adviceStatus(advice: TripAdvice, nowMs: number, t: Translate, surface: AdviceSurface): AdviceStatus | null {
  const { state, tight } = advice
  const details = state ? stateDetails(state, t, surface) : []
  const word = state && stateWord(state, nowMs, t)
  if (surface === 'card' && tight && state?.kind !== 'missed' && state?.kind !== 'gone') {
    details.push(t('directions.advice.status.change', { minutes: tight.minutes }))
  }
  if (!word && !details.length) return null
  return { kind: state?.kind ?? null, word, tone: state ? adviceTone(state.kind) : '', details }
}

const ADVICE_TONES: Partial<Record<AdviceKind, string>> = {
  hurry: 'text-amber-600 dark:text-amber-400',
  run: 'text-orange-600 dark:text-orange-400',
  missed: 'text-muted-foreground',
  gone: 'text-muted-foreground',
}

/** The board's word for the planned run, matching the advice. */
export function adviceReach(state: AdviceState | null): DepartureReachability {
  if (state?.kind === 'hurry' || state?.kind === 'run') return state.kind
  if (state?.kind === 'missed') return state.left ? 'departed' : 'unreachable'
  if (state?.kind === 'gone') return 'unreachable'
  return 'ok'
}

/** Accent for states that ask the rider to act; calm states and "leave now" read in plain ink. */
export function adviceTone(kind: AdviceKind): string {
  return ADVICE_TONES[kind] ?? ''
}

/** A run whose timetable the live feed contradicts. */
export const DOUBT_TONE = 'text-amber-700 dark:text-amber-400'

/** The board never mutes a run we only estimate you'll miss: the rider is often closer than we think. */
const MISS_TONE = 'text-orange-600 dark:text-orange-400'

const REACH_WORDS: Partial<Record<DepartureReachability, { key: string; tone: string }>> = {
  departed: { key: 'missed', tone: MISS_TONE },
  unreachable: { key: 'tooFar', tone: MISS_TONE },
  run: { key: 'run', tone: adviceTone('run') },
  hurry: { key: 'hurry', tone: adviceTone('hurry') },
}

/** The short word every surface uses for how reachable a run is; none when it's comfortable. */
export function reachWord(state: DepartureReachability, t: Translate): HintWord | null {
  const entry = REACH_WORDS[state]
  return entry ? { word: t(`directions.advice.short.${entry.key}`), tone: entry.tone } : null
}
