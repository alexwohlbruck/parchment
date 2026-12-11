import { describe, test, expect } from 'vitest'
import en from '@/lib/i18n/en-US.json'
import { translator } from '@/test/fixtures/guidance/nav-routes'
import {
  depCountdown,
  entrancePhrase,
  formatFareBreakdown,
  formatRentalFare,
  formatTimeRange,
  joinStatus,
  modeColor,
  movingDuration,
  railColorAt,
  railStyleAt,
  rideDirection,
  segmentRail,
  waitMinutes,
} from '@/lib/directions/trip-display'

const t = translator(en)
const NOW = new Date('2026-01-01T12:00:00Z').getTime()
const min = (n: number) => NOW + n * 60_000

describe('depCountdown', () => {
  test('reads "now" only at the rounded minute, never once departed', () => {
    expect(depCountdown(NOW, NOW, t).lead).toBe('now')
    // 20s out still rounds to 0 minutes, so it is "now"
    expect(depCountdown(NOW + 20_000, NOW, t)).toMatchObject({ lead: 'now', now: true })
    // 20s gone is negative, so it must not read "now"
    expect(depCountdown(NOW - 20_000, NOW, t)).toMatchObject({ lead: '1m ago', now: false })
  })

  test('counts minutes up to the hour', () => {
    expect(depCountdown(min(1), NOW, t).lead).toBe('1 min')
    expect(depCountdown(min(59), NOW, t).lead).toBe('59 min')
  })

  test('switches to hours past sixty minutes', () => {
    expect(depCountdown(min(60), NOW, t).lead).toBe('1h')
    expect(depCountdown(min(95), NOW, t).lead).toBe('1h 35m')
  })

  test('gives up on minutes an hour after departure', () => {
    expect(depCountdown(min(-30), NOW, t).lead).toBe('30m ago')
    expect(depCountdown(min(-90), NOW, t).lead).toBe('departed')
  })
})

describe('waitMinutes', () => {
  test('treats a sub-minute wait as timetable noise', () => {
    expect(waitMinutes({ waitSeconds: 59 })).toBe(0)
    expect(waitMinutes({})).toBe(0)
  })

  test('rounds a real wait to minutes', () => {
    expect(waitMinutes({ waitSeconds: 60 })).toBe(1)
    expect(waitMinutes({ waitSeconds: 100 })).toBe(2)
  })
})

describe('movingDuration', () => {
  test('subtracts waiting from the leg duration', () => {
    expect(movingDuration({ duration: 600, waitSeconds: 120 })).toBe(480)
  })

  test('never reports negative movement', () => {
    expect(movingDuration({ duration: 60, waitSeconds: 600 })).toBe(0)
  })
})

describe('entrancePhrase', () => {
  test('prefers a real entrance name', () => {
    expect(entrancePhrase({ role: 'entrance', name: 'Main St' }, t)).toBe('Enter at Main St')
    expect(entrancePhrase({ role: 'exit', name: 'Main St' }, t)).toBe('Exit at Main St')
  })

  test('uses a platform description only when entering', () => {
    expect(entrancePhrase({ description: '1 trains Downtown' }, t)).toBe('Enter · 1 trains Downtown')
    expect(entrancePhrase({ role: 'exit', description: '1 trains Downtown' }, t)).toBe('')
  })

  test('says nothing rather than fabricating', () => {
    expect(entrancePhrase(null, t)).toBe('')
    expect(entrancePhrase({}, t)).toBe('')
  })

  test('names an entrance by OSM name, then ref, then its corner', () => {
    const corner = 'Broadway & West 28th Street · NW corner'
    expect(entrancePhrase({ name: 'Main St', ref: 'S2', cornerLabel: corner }, t)).toBe('Enter at Main St')
    expect(entrancePhrase({ ref: 'S2', cornerLabel: corner }, t)).toBe('Enter at S2')
    expect(entrancePhrase({ role: 'exit', cornerLabel: corner, description: '1 trains Downtown' }, t))
      .toBe(`Exit at ${corner}`)
  })
})

describe('rideDirection', () => {
  test('leads with the signed direction, the terminal second', () => {
    expect(rideDirection({ directionLabel: 'Uptown & The Bronx', headsign: 'Inwood-207 St' }))
      .toEqual({ label: 'Uptown & The Bronx', toward: 'Inwood-207 St' })
  })

  test('does not repeat a terminal the label already names', () => {
    expect(rideDirection({ directionLabel: 'Jamaica', headsign: 'jamaica' })).toEqual({ label: 'Jamaica', toward: undefined })
  })

  test('falls back to the headsign, as without labels', () => {
    expect(rideDirection({ headsign: 'Coney Island' })).toEqual({ label: 'Coney Island' })
    expect(rideDirection({ lineLongName: 'Broadway Local' })).toEqual({ label: 'Broadway Local' })
  })
})

describe('joinStatus', () => {
  test('appends only when there is something to append', () => {
    expect(joinStatus('On time', 'crowded')).toBe('On time — crowded')
    expect(joinStatus('On time', null)).toBe('On time')
  })
})

describe('rail paint', () => {
  const entries = [
    { kind: 'waypoint' },
    { kind: 'segment', segment: { mode: 'walking', lineColor: null } },
    { kind: 'stop' },
    { kind: 'segment', segment: { mode: 'transit', lineColor: 'EE352E' } },
    { kind: 'waypoint' },
  ]

  test('takes colour from the nearest segment in that direction', () => {
    expect(railColorAt(entries, 2, 'above')).toBe(modeColor('walking'))
    expect(railColorAt(entries, 2, 'below')).toBe(modeColor('transit'))
  })

  test('falls back to the border colour past the ends', () => {
    expect(railColorAt(entries, 0, 'above')).toBe('bg-border')
    expect(railColorAt(entries, 4, 'below')).toBe('bg-border')
  })

  test('prefers a line colour over the mode class', () => {
    expect(railStyleAt(entries, 2, 'below')).toEqual({ background: '#EE352E' })
    expect(railStyleAt(entries, 2, 'above')).toEqual({})
  })

  test('paints a transit card rail with the line colour', () => {
    expect(segmentRail({ mode: 'transit', lineColor: 'EE352E' }))
      .toEqual({ style: { background: '#EE352E' } })
    expect(segmentRail({ mode: 'walking' })).toEqual({ class: modeColor('walking') })
  })

  test('falls back for an unknown mode', () => {
    expect(modeColor('teleport')).toBe('bg-parchment-500')
  })
})

describe('formatTimeRange', () => {
  test('drops the shared am/pm marker from the start', () => {
    const range = formatTimeRange(
      new Date('2026-06-12T15:30:00'),
      new Date('2026-06-12T15:48:00'),
    )
    expect(range).toBe('3:30 – 3:48 PM')
  })

  test('keeps both markers across noon', () => {
    const range = formatTimeRange(
      new Date('2026-06-12T11:50:00'),
      new Date('2026-06-12T12:10:00'),
    )
    expect(range).toBe('11:50 AM – 12:10 PM')
  })
})

describe('rental fares', () => {
  const pricing = { currency: 'USD', estimatedCost: 12.12, unlockPrice: 4.99, perMinuteRate: 0.41 }

  test('estimates the ride and spells out the rate card', () => {
    expect(formatRentalFare(pricing, t)).toBe('≈ $12.12')
    expect(formatFareBreakdown(pricing, t)).toBe('$4.99 unlock + $0.41/min')
  })

  test('leaves off a per-minute rate of zero', () => {
    expect(formatFareBreakdown({ ...pricing, perMinuteRate: 0 }, t)).toBe('$4.99 unlock')
  })
})
