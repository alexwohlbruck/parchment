import { describe, expect, test } from 'vitest'
import { exitStops, followingRuns, MAX_EXIT_WALK_SEC, runChoices, type RunChoiceInput } from './run-choices'
import type { VehicleCandidate } from './vehicle-switch'

const T = Date.parse('2026-11-08T20:00:00Z')
const min = (n: number) => T + n * 60_000

const run = (tripId: string, departs: number, arrives: number | null = departs + 10): VehicleCandidate => ({
  tripId,
  line: 'L',
  departureMs: min(departs),
  calls: arrives == null ? [] : [{ stop: 'alight', timeMs: min(arrives) }],
})

const input = (candidates: VehicleCandidate[], over: Partial<RunChoiceInput> = {}): RunChoiceInput => ({
  set: { candidates, known: ['alight'] },
  bookedTripId: 'booked',
  bookedMs: min(9),
  alightStop: 'alight',
  nowMs: T,
  toStopSec: 8 * 60,
  runFactor: 1.6,
  ...over,
})

const ids = (choices: ReturnType<typeof runChoices>) => choices.map(c => c.candidate.tripId)

describe('runChoices', () => {
  test('lists the runs in reach soonest first, the booked one marked', () => {
    const choices = runChoices(input([run('later', 14), run('booked', 9), run('after', 19)]))
    expect(ids(choices)).toEqual(['booked', 'later', 'after'])
    expect(choices.map(c => c.booked)).toEqual([true, false, false])
  })

  test('says which runs need a run to make', () => {
    const [soon, comfortable] = runChoices(input([run('booked', 6), run('later', 14)]))
    expect(soon.reach).toBe('run')
    expect(comfortable.reach).toBe('ok')
  })

  test('counts the wait left at the stop after the walk', () => {
    const [comfortable] = runChoices(input([run('booked', 14)]))
    expect(comfortable.spareSec).toBe(6 * 60)
  })

  test('keeps earlier runs out of reach, so the rider can still pick one, and drops ones already gone', () => {
    const choices = runChoices(input([run('gone', -1), run('far', 2), run('booked', 9)]))
    expect(ids(choices)).toEqual(['far', 'booked'])
    expect(choices[0].reach).toBe('unreachable')
  })

  test('skips runs that pass the stop the rider gets off at', () => {
    const express = { ...run('express', 12, null), calls: [{ stop: 'mid', timeMs: min(15) }] }
    const choices = runChoices(input([run('booked', 9), express], { set: { candidates: [run('booked', 9), express], known: ['mid', 'alight'] } }))
    expect(ids(choices)).toEqual(['booked'])
    expect(choices[0].arrivalMs).toBe(min(19))
  })

  test('keeps a run that could not be traced down the line', () => {
    const choices = runChoices(input([run('booked', 9), run('untraced', 12, null)]))
    expect(ids(choices)).toEqual(['booked', 'untraced'])
    expect(choices[1].arrivalMs).toBeUndefined()
  })

  test('without a trip id, the run leaving at the booked time is the booked one', () => {
    const choices = runChoices(input([run('a', 9.5), run('b', 14)], { bookedTripId: undefined }))
    expect(choices.map(c => c.booked)).toEqual([true, false])
  })
})

describe('runs that let the rider off early', () => {
  // A 4 to the planned stop, a 2 that leaves the route at 'split' a stop before it.
  const four = (tripId: string, departs: number) => ({ ...run(tripId, departs, departs + 12), calls: [{ stop: 'split', timeMs: min(departs + 9) }, { stop: 'alight', timeMs: min(departs + 12) }] })
  const two = (tripId: string, departs: number) => ({ ...run(tripId, departs, null), line: '2', calls: [{ stop: 'split', timeMs: min(departs + 9) }] })
  const early = (candidates: VehicleCandidate[], over: Partial<RunChoiceInput> = {}) =>
    runChoices(input(candidates, { set: { candidates, known: ['split', 'alight'] }, walkSec: 3 * 60, walks: new Map([['split', 7 * 60]]), ...over }))

  test('lists a run off a stop early when it reaches the door no later than the next run to the stop', () => {
    const choices = early([four('booked', 9), two('two', 12), four('next', 36)])
    expect(ids(choices)).toEqual(['booked', 'two', 'next'])
    expect(choices[1].exit).toEqual({ stop: 'split', timeMs: min(21), walkSec: 7 * 60 })
    expect(choices[1].doorMs).toBe(min(28))
    expect(choices[0].doorMs).toBe(min(24))
  })

  test('marks the run in reach that gets to the door first', () => {
    const choices = early([four('gone', 2), two('two', 10), four('booked', 14)])
    expect(choices.find(c => c.soonest)?.candidate.tripId).toBe('two')
    expect(choices[0].reach).toBe('unreachable')
  })

  test('leaves out one slower to the door than the next run to the stop', () => {
    expect(ids(early([four('booked', 9), two('two', 11), four('next', 11.5)]))).toEqual(['booked', 'next'])
  })

  test('leaves them out when the walk is too long, not yet known, or a ride follows', () => {
    const candidates = [four('booked', 9), two('two', 12)]
    expect(ids(early(candidates, { walks: new Map([['split', MAX_EXIT_WALK_SEC + 60]]) }))).toEqual(['booked'])
    expect(ids(early(candidates, { walks: new Map() }))).toEqual(['booked'])
    expect(ids(early(candidates, { walkSec: null }))).toEqual(['booked'])
  })

  test('marks nothing soonest when every run gets off at the planned stop', () => {
    expect(early([four('booked', 9), four('next', 20)]).some(c => c.soonest)).toBe(false)
  })

  test('names only runs to the planned stop as the ones that follow', () => {
    const choices = early([four('booked', 9), two('two', 12), four('next', 36)])
    expect(ids(followingRuns(choices, min(9)))).toEqual(['next'])
  })

  test('asks for the walk from each stop where a run leaves the route', () => {
    expect(exitStops({ candidates: [four('a', 9), two('b', 12), two('c', 20)], known: ['split', 'alight'] }, 'alight')).toEqual(['split'])
  })
})

describe('followingRuns', () => {
  test('names the next runs after the booked one, from the same list', () => {
    const choices = runChoices(input([run('booked', 9), run('later', 14), run('after', 19), run('last', 25)]))
    expect(ids(followingRuns(choices, min(9)))).toEqual(['later', 'after'])
  })

  test('leaves out an earlier run the rider could switch to', () => {
    const choices = runChoices(input([run('sooner', 9), run('booked', 14), run('later', 19)], { toStopSec: 4 * 60 }))
    expect(ids(followingRuns(choices, min(14)))).toEqual(['later'])
  })
})
