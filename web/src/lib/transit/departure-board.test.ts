import { describe, expect, test } from 'vitest'
import {
  boardRuns,
  boardWindow,
  boardingFloorMs,
  boardingIndex,
  departureCard,
  departurePool,
  isCurrentDeparture,
  runAlert,
  runRoute,
} from '@/lib/transit/departure-board'
import { alertQueryForSegment } from '@/lib/transit/alert-query'
import type { DepartureOption } from '@/lib/transit/departure-board.types'
import type { ServiceAlert } from '@/types/transit.types'
import en from '@/lib/i18n/en-US.json'
import { translator } from '@/test/fixtures/guidance/nav-routes'

const t = translator(en)
const T0 = Date.parse('2026-06-12T12:00:00Z')
const iso = (min: number) => new Date(T0 + min * 60_000).toISOString()
const dep = (min: number, extra: object = {}) => ({
  departureTime: iso(min),
  route: { shortName: '4' },
  headsign: 'Uptown',
  ...extra,
})
const run = (min: number, extra: Partial<DepartureOption> = {}): DepartureOption => ({
  ms: T0 + min * 60_000,
  label: '',
  realTime: false,
  ...extra,
})

describe('boardingFloorMs', () => {
  const walk = { mode: 'walking', endTime: iso(10), waitSeconds: 120 }
  const ride = { mode: 'transit', startTime: iso(10) }
  test('the first boarding moves with the requested departure', () => {
    expect(boardingFloorMs([walk, ride], 1, T0, T0 + 5 * 60_000)).toBe(T0 + 15 * 60_000)
  })
  test('a later boarding starts when the rider reaches the platform', () => {
    const second = { mode: 'transit', startTime: iso(30) }
    expect(boardingFloorMs([ride, walk, second], 2, T0, T0)).toBe(T0 + 8 * 60_000)
    expect(boardingFloorMs([ride, second], 1, T0, T0)).toBe(T0 + 30 * 60_000)
  })
})

describe('departurePool', () => {
  test('keeps the leg’s line and prefers its direction id', () => {
    const all = [dep(1, { directionId: 0 }), dep(2, { directionId: 1 }), dep(3, { route: { shortName: '6' } })]
    expect(departurePool(all, { lineName: '4', directionId: 1 })).toEqual([all[1]])
    expect(departurePool(all, { lineName: '4', directionId: 7 })).toEqual([all[0], all[1]])
  })
  test('falls back to headsign, and to the whole line when it matches fewer than 2', () => {
    const all = [dep(1), dep(2), dep(3, { headsign: 'Downtown' })]
    expect(departurePool(all, { lineName: '4', headsign: 'uptown' })).toEqual([all[0], all[1]])
    expect(departurePool(all, { lineName: '4', headsign: 'Downtown' })).toEqual(all)
  })
  test('a merged leg matches any of its interchangeable routes', () => {
    const all = [dep(1), dep(2, { route: { shortName: '5' } }), dep(3, { route: { shortName: '6' } })]
    expect(
      departurePool(all, { routeOptions: [{ shortName: '4' }, { shortName: '5' }], directionId: null }),
    ).toHaveLength(3 - 1)
  })
})

describe('boardRuns', () => {
  const seg = { lineName: '4', lineColor: 'green', lineTextColor: 'white' }
  test('merges rows for the same minute, sorts, and drops runs before the window', () => {
    const runs = boardRuns(
      [
        dep(5, { cancelled: true }),
        dep(5, { realTime: true, delay: 60, scheduledDepartureTime: iso(4), trip: { id: 't5' } }),
        dep(2, { cancelled: true }),
        dep(-40),
      ],
      seg,
      T0 - 30 * 60_000,
    )
    expect(runs.map(r => r.ms)).toEqual([T0 + 2 * 60_000, T0 + 5 * 60_000])
    expect(runs[0].cancelled).toBe(true)
    expect(runs[1]).toMatchObject({
      realTime: true,
      cancelled: false,
      delaySec: 60,
      scheduledMs: T0 + 4 * 60_000,
      tripId: 't5',
      route: { shortName: '4', color: 'green', textColor: 'white' },
    })
  })
})

describe('boardWindow', () => {
  test('shows the last 8 departed runs and at least 12 upcoming', () => {
    const runs = Array.from({ length: 40 }, (_, i) => run(i - 15))
    const shown = boardWindow(runs, T0, T0 + 60_000)
    expect(shown).toHaveLength(8 + 12)
    expect(shown[0].ms).toBe(T0 - 8 * 60_000)
  })
  test('reaches past 12 to keep the planned run and the one after it', () => {
    const runs = Array.from({ length: 30 }, (_, i) => run(i))
    expect(boardWindow(runs, T0, T0 + 20 * 60_000).at(-1)!.ms).toBe(T0 + 21 * 60_000)
  })
})

describe('run helpers', () => {
  test('boardingIndex is the first transit leg with a located stop', () => {
    expect(boardingIndex([{ mode: 'walking' }, { mode: 'transit' }, { mode: 'transit', departureStop: { location: {} } }])).toBe(2)
  })
  test('isCurrentDeparture allows half a minute either way', () => {
    expect(isCurrentDeparture({ startTime: iso(0) }, T0 + 29_000)).toBe(true)
    expect(isCurrentDeparture({ startTime: iso(0) }, T0 + 30_000)).toBe(false)
  })
  test('runRoute takes the colours of the matching interchangeable route', () => {
    const seg = { routeOptions: [{ shortName: '5', color: 'red', textColor: null }] }
    expect(runRoute(seg, '5')).toEqual({ shortName: '5', color: 'red', textColor: undefined })
  })
  test('runAlert matches the feed-local trip id only', () => {
    const alert = { id: 'a', informedEntities: [{ tripId: 't1' }] } as unknown as ServiceAlert
    expect(runAlert([alert], 'mta_t1')).toBe(alert)
    expect(runAlert([alert], 'mta_t2')).toBeUndefined()
    expect(runAlert([alert], undefined)).toBeUndefined()
  })
})

describe('departureCard', () => {
  const seg = { startTime: iso(5), lineName: '4' }
  test('the planned run is not clickable and reports a real delay', () => {
    const card = departureCard(
      seg,
      run(5, { label: '12:05', realTime: true, delaySec: 180, scheduledMs: T0 + 2 * 60_000 }),
      'ok',
      T0,
      undefined,
      t,
    )
    expect(card).toMatchObject({ planned: true, clickable: false, live: true, delaySec: 180 })
    expect(card.title).toBe('Planned departure — 3 min late')
    expect(card.scheduledSub).toBeDefined()
  })
  test('other runs describe their reachability and stay selectable', () => {
    const at = (state: Parameters<typeof departureCard>[2], extra = {}) =>
      departureCard(seg, run(9, { label: '12:09', ...extra }), state, T0, undefined, t)
    expect(at('ok').title).toBe('Switch to the 4 at 12:09')
    expect(at('hurry')).toMatchObject({ hurry: true, clickable: true })
    expect(at('run').title).toBe('Catchable if you run — the 4 leaves at 12:09')
    expect(at('departed').title).toBe('Departed at 12:09')
    expect(at('ok', { cancelled: true })).toMatchObject({ cancelled: true, arriving: false })
    expect(at('ok', { delaySec: 30, scheduledMs: T0 }).scheduledSub).toBeUndefined()
  })

  test('a doubted run says so, unless it has already left or been cancelled', () => {
    const at = (state: Parameters<typeof departureCard>[2], extra = {}) =>
      departureCard(seg, run(9, { label: '12:09', ...extra }), state, T0, undefined, t, true)
    expect(at('hurry')).toMatchObject({ mayNotRun: true })
    expect(at('ok').title).toMatch(/^May not run/)
    expect(at('departed').mayNotRun).toBe(false)
    expect(at('ok', { cancelled: true }).mayNotRun).toBe(false)
  })
})

describe('alertQueryForSegment', () => {
  test('splits feed-prefixed ids and gathers every stop and merged route', () => {
    expect(
      alertQueryForSegment({
        transitDetails: {
          route: { id: 'mta_4' },
          routeOptions: [{ id: 'mta_5' }, { id: 'mta_4' }],
          departureStop: { id: 'mta_A' },
          stops: [{ id: 'mta_B' }],
          arrivalStop: { id: 'mta_C' },
          trip: { id: 'mta_t1' },
        },
      }),
    ).toEqual({ feedId: 'mta', routeIds: ['4', '5'], stopIds: ['A', 'B', 'C'], tripIds: ['t1'] })
  })
  test('a leg without a feed-prefixed route has nothing to ask', () => {
    expect(alertQueryForSegment({ transitDetails: {} })).toBeNull()
    expect(alertQueryForSegment({})).toBeNull()
  })
})
