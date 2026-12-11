import { describe, expect, test } from 'vitest'
import {
  isPastEntry,
  pickupBefore,
  tripTimelineEntries,
  verbOf,
} from '@/lib/directions/trip-timeline'

type Wp = { role: string; id: string }
const fallback = {
  origin: () => ({ role: 'origin', id: 'made-origin' }),
  destination: () => ({ role: 'destination', id: 'made-destination' }),
  stopLabel: 'Stop',
}
const seg = (mode: string, legIndex = 0, extra: object = {}) => ({ mode, legIndex, ...extra })

describe('tripTimelineEntries', () => {
  test('brackets the legs with the requested ends and puts a via at the end of its leg', () => {
    const wps: Wp[] = [
      { role: 'origin', id: 'a' },
      { role: 'via', id: 'b' },
      { role: 'destination', id: 'c' },
    ]
    const entries = tripTimelineEntries(
      [seg('walking', 0), seg('transit', 0), seg('walking', 1)],
      wps,
      fallback,
    )
    expect(entries.map(e => (e.kind === 'waypoint' ? `wp:${e.wp.id}@${e.after}` : `${e.kind}:${e.segmentIndex}`))).toEqual([
      'wp:a@-1',
      'segment:0',
      'segment:1',
      'wp:b@1',
      'segment:2',
      'wp:c@2',
    ])
  })

  test('makes up the ends a request does not name', () => {
    const entries = tripTimelineEntries<Wp>([seg('walking')], [], fallback)
    expect(entries[0]).toMatchObject({ kind: 'waypoint', waypointIndex: 0, wp: { id: 'made-origin' } })
    expect(entries.at(-1)).toMatchObject({ kind: 'waypoint', waypointIndex: 1, after: 0, wp: { id: 'made-destination' } })
  })

  test('adds a pickup before a leg on the traveller’s own vehicle reached on foot', () => {
    const segs = [
      seg('walking'),
      seg('cycling', 0, { ownership: 'personal', vehicle: { name: 'Blue bike' }, start: { label: 'Rack' }, startTime: 'T' }),
    ]
    expect(pickupBefore(segs, 1)).toEqual({ kind: 'pickup', segmentIndex: 1, mode: 'cycling', vehicle: 'Blue bike', label: 'Rack', time: 'T' })
    expect(pickupBefore(segs, 0)).toBeNull()
    expect(pickupBefore([seg('driving'), segs[1]], 1)).toBeNull()
    expect(tripTimelineEntries<Wp>(segs, [], fallback).map(e => e.kind)).toEqual(['waypoint', 'segment', 'pickup', 'segment', 'waypoint'])
  })
})

describe('isPastEntry', () => {
  const entries = tripTimelineEntries<Wp>([seg('walking'), seg('transit'), seg('walking')], [], fallback)
  test('nothing is past without a live position', () => {
    expect(entries.some(e => isPastEntry(e, null, 3))).toBe(false)
  })
  test('legs before the current one are past, the destination never is', () => {
    expect(entries.map(e => isPastEntry(e, 2, 3))).toEqual([true, true, true, false, false])
  })
})

describe('verbOf', () => {
  test('names how a leg is travelled, telling a scooter from a bike', () => {
    expect(verbOf({ mode: 'walking' })).toBe('walking')
    expect(verbOf({ mode: 'biking' })).toBe('cycling')
    expect(verbOf({ mode: 'cycling', sharedMobilityDetails: { vehicleType: 'scooter' } })).toBe('scooter')
    expect(verbOf({ mode: 'transit' })).toBeNull()
  })
})
