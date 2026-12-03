import { describe, expect, test } from 'vitest'
import { buildNavRoute, pointAt, stepIndexAt } from './nav-route'
import { describeHandoff, dueHandoff, handoffTransition, type Handoff } from './handoff'
import { polyline } from '@/test/fixtures/guidance/nav-routes'
import type { PuckState } from './guidance-engine'

const drive = polyline([[0, 500]])
const walk = polyline([[90, 200]], drive.at(-1))
const route = buildNavRoute([
  { mode: 'driving', geometry: drive },
  { mode: 'walking', geometry: walk },
])
const segments = [
  { mode: 'driving', duration: 60 },
  { mode: 'walking', duration: 180, end: { label: 'Cafe' } },
]
const puck = (s: number, speed = 10): PuckState => ({ position: pointAt(route, s), bearing: 0, s, speed, snapped: true, stepIndex: stepIndexAt(route, s), estimated: false })

describe('describeHandoff', () => {
  test.each([
    [{ mode: 'driving' }, { mode: 'walking' }, 'park'],
    [{ mode: 'cycling', ownership: 'shared' }, { mode: 'walking' }, 'dock-bike'],
    [{ mode: 'biking' }, { mode: 'walking' }, 'lock-bike'],
    [{ mode: 'walking' }, { mode: 'cycling', ownership: 'shared' }, 'unlock-bike'],
    [{ mode: 'walking' }, { mode: 'driving' }, 'get-in-car'],
  ])('%o → %o is %s', (from, to, kind) => {
    expect(describeHandoff([from, to], 0)?.kind).toBe(kind)
  })

  test('docking names the destination station and its free docks', () => {
    const handoff = describeHandoff(
      [{ mode: 'cycling', ownership: 'shared', sharedMobilityDetails: { toStationName: 'W 52 St', availableDocks: 6 } }, { mode: 'walking' }],
      0,
    )
    expect(handoff).toMatchObject({ station: 'W 52 St', docks: 6 })
  })
})

describe('dueHandoff', () => {
  test('appears near the end of a segment, not before', () => {
    expect(dueHandoff(route, puck(300), segments, 0)).toBeNull()
    expect(dueHandoff(route, puck(470), segments, 0)).toMatchObject({ kind: 'park', nextDuration: 180, nextEnd: 'Cafe' })
  })

  test('appears early once a drive has stopped close to its end', () => {
    expect(dueHandoff(route, puck(300, 0.5), segments, 25)?.kind).toBe('park')
  })

  test('never for the last segment', () => {
    expect(dueHandoff(route, puck(690, 1), segments, 30)).toBeNull()
  })
  test('leaves stops to live transit guidance', () => {
    const toTransit = [{ mode: 'driving' }, { mode: 'transit' }]
    expect(dueHandoff(route, puck(470), toTransit, 0)).toBeNull()
  })
})

describe('handoffTransition', () => {
  const card = (from: number) => ({ from }) as Handoff

  test('shows and reads a newly due handoff', () => {
    expect(handoffTransition(null, card(1), new Set())).toEqual({ settle: null, show: card(1) })
  })

  test('keeps the card that is still due without reading it again', () => {
    expect(handoffTransition(card(1), card(1), new Set())).toEqual({ settle: null, show: null })
  })

  test('settles a card the traveller has moved past', () => {
    expect(handoffTransition(card(1), null, new Set())).toEqual({ settle: 1, show: null })
  })

  test('settles the old card and shows the next when another is already due', () => {
    expect(handoffTransition(card(1), card(2), new Set())).toEqual({ settle: 1, show: card(2) })
  })

  test('does not bring back a handoff already answered', () => {
    expect(handoffTransition(null, card(1), new Set([1]))).toEqual({ settle: null, show: null })
  })
})
