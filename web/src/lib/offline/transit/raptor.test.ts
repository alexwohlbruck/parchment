import { describe, expect, it } from 'vitest'
import { decodeTimetable, departuresFrom, localMidnight } from './timetable'
import { planJourneys } from './raptor'
import { T, ZONE, timetablePkg } from '@/test/fixtures/offline/offline-fixtures'

describe('transit planning', () => {
  const tt = decodeTimetable(timetablePkg)
  const day0 = localMidnight('20261123', ZONE)

  it('reads local midnight in the feed time zone', () => {
    expect(new Date(day0 * 1000).toISOString()).toBe('2026-11-23T05:00:00.000Z')
  })

  it('changes lines at a shared stop, catching the first onward run after arriving', () => {
    const journey = planJourneys(tt, {
      access: new Map([[0, 0]]),
      egress: new Map([[2, 0]]),
      departAfter: day0 + T(8, 50),
    }).at(-1)!
    const rides = journey.legs.filter(l => l.kind === 'ride')
    expect(rides.map(r => tt.pkg.trips[r.run.trip].tripId)).toEqual(['a1', 'b2'])
    expect(journey.arrive).toBe(day0 + T(9, 30))
  })

  it('only runs trips on their service days', () => {
    const query = { access: new Map([[0, 0]]), egress: new Map([[2, 0]]) }
    const monday = planJourneys(tt, { ...query, departAfter: day0 + T(8, 50) })
    const tuesday = planJourneys(tt, { ...query, departAfter: day0 + 86_400 + T(8, 50) })
    expect(monday.at(-1)!.rides).toBe(2)
    expect(tuesday[0].rides).toBe(1)
    expect(tuesday[0].arrive).toBe(day0 + 86_400 + T(9, 12))
  })

  it('lists departures soonest first, skipping a line that ends here', () => {
    const board = departuresFrom(tt, 1, day0 + T(9), 2)
    expect(board.map(d => tt.pkg.trips[d.run.trip].tripId)).toEqual(['b1', 'b2'])
  })
})
