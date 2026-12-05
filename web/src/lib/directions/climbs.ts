import { GRADE_SMOOTHING, smoothedProfile, type ChartDataPoint } from './elevation-profile'

export type ClimbCategory = 'HC' | '1' | '2' | '3' | '4'

export interface Climb {
  startDistance: number
  endDistance: number
  /** Metres. */
  length: number
  /** Metres. */
  gain: number
  /** Percent. */
  averageGrade: number
  /** Percent, steepest over any 100 m of the climb. */
  maxGrade: number
  /** Length (m) × average grade (%). */
  score: number
  /** Null for a climb too small to categorise. */
  category: ClimbCategory | null
}

const MIN_LENGTH = 300
const MIN_GAIN = 15
const MIN_GRADE = 3
const STEEPEST_WINDOW = 100

/** Score floors, Strava's: length in metres times average grade in percent. */
const CATEGORY_FLOORS: Array<[ClimbCategory, number]> = [
  ['HC', 80_000],
  ['1', 64_000],
  ['2', 32_000],
  ['3', 16_000],
  ['4', 8_000],
]

export function climbCategory(score: number): ClimbCategory | null {
  return CATEGORY_FLOORS.find(([, floor]) => score >= floor)?.[0] ?? null
}

/** How far the road may fall back from the top so far before the climb is over: small dips are part of it. */
const dipTolerance = (gain: number) => Math.min(40, Math.max(10, gain * 0.15))
/** How far it may run without a new high point before the climb is over. */
const flatTolerance = (length: number) => Math.max(500, length * 0.25)

function steepest(samples: ChartDataPoint[], from: number, to: number): number {
  let max = 0
  let j = from
  for (let i = from; i < to; i++) {
    while (j < to && samples[j].distance - samples[i].distance < STEEPEST_WINDOW) j++
    const span = samples[j].distance - samples[i].distance
    if (span > 0) max = Math.max(max, ((samples[j].elevation - samples[i].elevation) / span) * 100)
    if (j === to) break
  }
  return max
}

/**
 * The climbs on a profile, in order. The profile is smoothed first; a climb
 * runs from a low point to the highest point reached before the road drops or
 * levels off for good, and must be long, high and steep enough to count.
 */
export function detectClimbs(data: ChartDataPoint[]): Climb[] {
  if (data.length < 2) return []
  const total = data[data.length - 1].distance - data[0].distance
  const step = Math.min(50, Math.max(10, total / 3000))
  const samples = smoothedProfile(data, step, GRADE_SMOOTHING)
  const climbs: Climb[] = []

  let i = 0
  while (i < samples.length - 1) {
    if (samples[i + 1].elevation <= samples[i].elevation) {
      i++
      continue
    }
    const start = i
    let peak = i
    for (let j = i + 1; j < samples.length; j++) {
      const e = samples[j].elevation
      if (e > samples[peak].elevation) {
        peak = j
        continue
      }
      const gain = samples[peak].elevation - samples[start].elevation
      const length = samples[peak].distance - samples[start].distance
      if (
        e <= samples[start].elevation ||
        samples[peak].elevation - e > dipTolerance(gain) ||
        samples[j].distance - samples[peak].distance > flatTolerance(length)
      ) break
    }

    const length = samples[peak].distance - samples[start].distance
    const gain = samples[peak].elevation - samples[start].elevation
    const averageGrade = length > 0 ? (gain / length) * 100 : 0
    if (length >= MIN_LENGTH && gain >= MIN_GAIN && averageGrade >= MIN_GRADE) {
      const score = length * averageGrade
      climbs.push({
        startDistance: samples[start].distance,
        endDistance: samples[peak].distance,
        length,
        gain,
        averageGrade,
        maxGrade: Math.max(averageGrade, steepest(samples, start, peak)),
        score,
        category: climbCategory(score),
      })
    }
    i = Math.max(peak, i + 1)
  }
  return climbs
}
