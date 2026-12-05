/**
 * Open/closed resolution against a place's own clock.
 *
 * Two failure modes drove this. A span running past midnight — `22:00-02:00` —
 * was compared as two clock strings, so `23:00 >= 22:00 && 23:00 <= 02:00` came
 * out false and a bar that was busy read as closed all night. And the status
 * was computed from the *browser's* clock in one place and the *place's* in
 * another, so the same page could disagree with itself about a place abroad.
 *
 * Time is frozen per test: "open now" is only meaningful against a known now.
 */

import { describe, it, expect, afterEach, vi } from 'vitest'
import {
  resolveOpeningStatus,
  isPlaceOpenNow,
  isPlaceOpenAt,
  isPlaceOpenUntil,
  getTimezoneDifference,
  formatRawHours,
  describeOpeningStatus,
  openingStatusLine,
} from '@/lib/place/place-hours'
import type { OpeningHours, OpeningTime } from '@/types/place.types'

function hours(regularHours: OpeningTime[], over: Partial<OpeningHours> = {}): OpeningHours {
  return {
    regularHours,
    isOpen24_7: false,
    isPermanentlyClosed: false,
    isTemporarilyClosed: false,
    ...over,
  }
}

/** Freeze the clock at an exact UTC instant. */
function freeze(iso: string) {
  vi.useFakeTimers()
  vi.setSystemTime(new Date(iso))
}

afterEach(() => vi.useRealTimers())

// 2026-08-17 is a Monday.
const MON = 1
const TUE = 2
const SAT = 6
const SUN = 0

describe('overnight spans', () => {
  const bar = hours([{ day: SAT, open: '22:00', close: '02:00' }])

  it('is open before midnight', () => {
    freeze('2026-08-22T23:30:00Z') // Saturday 23:30 UTC
    expect(isPlaceOpenNow(bar, 'UTC')).toBe(true)
  })

  it('is open after midnight, on the following day', () => {
    freeze('2026-08-23T01:00:00Z') // Sunday 01:00 UTC
    expect(isPlaceOpenNow(bar, 'UTC')).toBe(true)
  })

  it('is closed once the span ends', () => {
    freeze('2026-08-23T02:30:00Z') // Sunday 02:30 UTC
    expect(isPlaceOpenNow(bar, 'UTC')).toBe(false)
  })

  it('is closed before it opens', () => {
    freeze('2026-08-22T21:00:00Z') // Saturday 21:00 UTC
    expect(isPlaceOpenNow(bar, 'UTC')).toBe(false)
  })

  it('reports the closing time on the far side of midnight', () => {
    freeze('2026-08-22T23:30:00Z')
    expect(resolveOpeningStatus(bar, 'UTC')?.closesAt).toBe('02:00')
  })
})

describe('ordinary spans', () => {
  const shop = hours([
    { day: MON, open: '09:00', close: '17:00' },
    { day: TUE, open: '09:00', close: '17:00' },
  ])

  it('is open inside the span', () => {
    freeze('2026-08-17T12:00:00Z')
    expect(isPlaceOpenNow(shop, 'UTC')).toBe(true)
  })

  it('is closed before opening, and says when it opens', () => {
    freeze('2026-08-17T08:00:00Z')
    const status = resolveOpeningStatus(shop, 'UTC')

    expect(status?.isOpen).toBe(false)
    expect(status?.opensAt).toBe('09:00')
    expect(status?.opensDay).toBeUndefined() // later today
  })

  it('points at another day once today is over', () => {
    freeze('2026-08-17T18:00:00Z')
    const status = resolveOpeningStatus(shop, 'UTC')

    expect(status?.opensAt).toBe('09:00')
    expect(status?.opensDay).toBe(TUE)
  })

  it('wraps around the end of the week to find the next opening', () => {
    // Sunday evening, with hours only on Monday.
    freeze('2026-08-23T20:00:00Z')
    const status = resolveOpeningStatus(hours([{ day: MON, open: '09:00', close: '17:00' }]), 'UTC')

    expect(status?.opensDay).toBe(MON)
  })

  it('treats a closing time as exclusive', () => {
    freeze('2026-08-17T17:00:00Z')
    expect(isPlaceOpenNow(shop, 'UTC')).toBe(false)
  })
})

describe('the place clock decides, not the browser clock', () => {
  const tokyoShop = hours([{ day: MON, open: '09:00', close: '17:00' }])

  it('is open when it is midday in Tokyo and still Sunday night in New York', () => {
    // 2026-08-17T03:00Z = Monday noon in Tokyo, Sunday 23:00 in New York.
    freeze('2026-08-17T03:00:00Z')

    expect(isPlaceOpenNow(tokyoShop, 'Asia/Tokyo')).toBe(true)
    expect(isPlaceOpenNow(tokyoShop, 'America/New_York')).toBe(false)
  })
})

describe('non-schedule states', () => {
  it.each([
    ['isOpen24_7', { isOpen24_7: true }, true, 'open24_7'],
    ['isPermanentlyClosed', { isPermanentlyClosed: true }, false, 'permanentlyClosed'],
    ['isTemporarilyClosed', { isTemporarilyClosed: true }, false, 'temporarilyClosed'],
  ] as const)('%s short-circuits the schedule', (_label, flag, isOpen, state) => {
    freeze('2026-08-17T12:00:00Z')
    const status = resolveOpeningStatus(hours([], flag), 'UTC')

    expect(status?.state).toBe(state)
    expect(status?.isOpen).toBe(isOpen)
  })

  it('is indeterminate without any hours', () => {
    freeze('2026-08-17T12:00:00Z')
    expect(isPlaceOpenNow(hours([]), 'UTC')).toBeNull()
    expect(isPlaceOpenNow(null, 'UTC')).toBeNull()
  })
})

describe('timezone notice', () => {
  it('is absent when the place shares the device offset', () => {
    freeze('2026-08-17T12:00:00Z')
    // Nothing to tell the reader when the place keeps their own clock.
    const deviceZone = Intl.DateTimeFormat().resolvedOptions().timeZone
    expect(getTimezoneDifference(deviceZone)).toBeNull()
  })

  it('is absent for a different zone on the same offset', () => {
    freeze('2026-08-17T12:00:00Z')
    // A notice reading "the same time as you, elsewhere" is pure noise, so the
    // comparison is on offsets rather than zone names.
    expect(getTimezoneDifference('Europe/Lisbon', 'en-US')).toEqual(
      getTimezoneDifference('Europe/London', 'en-US'),
    )
  })

  it('reports the place clock when the offset differs', () => {
    freeze('2026-08-17T03:00:00Z')
    const notice = getTimezoneDifference('Asia/Tokyo', 'en-US')

    expect(notice?.localTime).toBe('12:00 PM')
    expect(notice?.label).toBe('GMT+9')
  })

  it('is absent without a timezone, and survives a bad one', () => {
    freeze('2026-08-17T12:00:00Z')
    expect(getTimezoneDifference(undefined)).toBeNull()
    expect(getTimezoneDifference('Not/AZone')).toBeNull()
  })
})

describe('the raw expression, when nothing can be derived from it', () => {
  it('reads the rules on one line', () => {
    expect(formatRawHours(hours([], { rawText: 'Apr-Oct Mo-Su 09:00-18:00; Nov-Mar 10:00-16:00' })))
      .toBe('Apr-Oct Mo-Su 09:00-18:00 · Nov-Mar 10:00-16:00')
  })

  it('unwraps a value that is nothing but a comment', () => {
    // The quotes are syntax, not something the reader needs to see.
    expect(formatRawHours(hours([], { rawText: '"Temporarily closed"' }))).toBe(
      'Temporarily closed',
    )
  })

  it('is empty when there is no original text to fall back on', () => {
    expect(formatRawHours(hours([]))).toBe('')
    expect(formatRawHours(null)).toBe('')
  })
})

describe('hours that meet at midnight', () => {
  it('closes when the last adjoining span ends', () => {
    const late = hours([
      { day: MON, open: '18:00', close: '00:00' },
      { day: TUE, open: '00:00', close: '02:00' },
    ])
    freeze('2026-08-17T20:00:00Z') // Monday 20:00 UTC
    expect(resolveOpeningStatus(late, 'UTC')?.closesAt).toBe('02:00')
  })

  it('never closes when every day runs midnight to midnight', () => {
    const always = [0, 1, 2, 3, 4, 5, 6].map(day => ({ day, open: '00:00', close: '00:00' }))
    freeze('2026-08-17T20:00:00Z')
    expect(resolveOpeningStatus(hours(always), 'UTC')?.state).toBe('open24_7')
  })
})

describe('open at a chosen time', () => {
  const cafe = hours([{ day: MON, open: '07:00', close: '22:00' }])
  const bar = hours([{ day: SAT, open: '22:00', close: '02:00' }])

  it('checks the named day', () => {
    expect(isPlaceOpenAt(cafe, '09:00', MON)).toBe(true)
    expect(isPlaceOpenAt(cafe, '06:30', MON)).toBe(false)
    expect(isPlaceOpenAt(cafe, '09:00', TUE)).toBe(false)
  })

  it('finds the small hours inside the night before', () => {
    expect(isPlaceOpenAt(bar, '01:00', SUN)).toBe(true)
    expect(isPlaceOpenAt(bar, '01:00', SAT)).toBe(false)
  })

  it('reads a time already past as tomorrow\'s when no day is named', () => {
    freeze('2026-08-16T23:00:00Z') // Sunday 23:00 UTC
    expect(isPlaceOpenAt(cafe, '09:00', null, 'UTC')).toBe(true)
    freeze('2026-08-17T23:00:00Z') // Monday 23:00 UTC
    expect(isPlaceOpenAt(cafe, '09:00', null, 'UTC')).toBe(false)
  })

  it('uses the place\'s own day when none is named', () => {
    freeze('2026-08-18T00:30:00Z') // Tuesday in UTC, still Monday in New York
    expect(isPlaceOpenAt(cafe, '21:30', null, 'America/New_York')).toBe(true)
    expect(isPlaceOpenAt(cafe, '21:30', null, 'UTC')).toBe(false)
  })
})

describe('open until', () => {
  const cafe = hours([{ day: MON, open: '07:00', close: '22:00' }])
  const bar = hours([{ day: SAT, open: '22:00', close: '02:00' }])
  const split = hours([
    { day: MON, open: '07:00', close: '14:00' },
    { day: MON, open: '17:00', close: '23:00' },
  ])

  it('from now, needs the place open all the way to the time', () => {
    freeze('2026-08-17T15:00:00Z') // Monday 15:00 UTC
    expect(isPlaceOpenUntil(cafe, '21:00', null, 'UTC')).toBe(true)
    expect(isPlaceOpenUntil(cafe, '22:00', null, 'UTC')).toBe(true)
    expect(isPlaceOpenUntil(cafe, '22:30', null, 'UTC')).toBe(false)
    expect(isPlaceOpenUntil(split, '22:00', null, 'UTC')).toBe(false)
  })

  it('from now, follows a span past midnight', () => {
    freeze('2026-08-22T23:00:00Z') // Saturday 23:00 UTC
    expect(isPlaceOpenUntil(bar, '01:00', null, 'UTC')).toBe(true)
    expect(isPlaceOpenUntil(bar, '03:00', null, 'UTC')).toBe(false)
    freeze('2026-08-23T01:00:00Z') // Sunday 01:00 UTC
    expect(isPlaceOpenUntil(bar, '02:00', null, 'UTC')).toBe(true)
  })

  it('from now, uses the place\'s clock, not the device\'s', () => {
    freeze('2026-08-17T23:00:00Z') // Monday 19:00 in New York
    expect(isPlaceOpenUntil(cafe, '22:00', null, 'America/New_York')).toBe(true)
    expect(isPlaceOpenUntil(cafe, '22:00', null, 'UTC')).toBe(false)
  })

  it('on a named day, matches hours that run to the time or later', () => {
    expect(isPlaceOpenUntil(cafe, '22:00', MON)).toBe(true)
    expect(isPlaceOpenUntil(cafe, '22:30', MON)).toBe(false)
    expect(isPlaceOpenUntil(cafe, '06:00', MON)).toBe(false)
    expect(isPlaceOpenUntil(cafe, '21:00', TUE)).toBe(false)
    expect(isPlaceOpenUntil(split, '22:00', MON)).toBe(true)
  })

  it('on a named day, reads a time before opening as past midnight', () => {
    expect(isPlaceOpenUntil(bar, '01:00', SAT)).toBe(true)
    expect(isPlaceOpenUntil(bar, '03:00', SAT)).toBe(false)
    expect(isPlaceOpenUntil(bar, '01:00', SUN)).toBe(false)
  })

  it('has no answer without a schedule', () => {
    expect(isPlaceOpenUntil(null, '22:00', null)).toBeNull()
    expect(isPlaceOpenUntil(hours([], { isOpen24_7: true }), '22:00', null)).toBe(true)
    expect(isPlaceOpenAt(hours([], { isTemporarilyClosed: true }), '22:00', MON)).toBe(false)
  })
})

describe('describeOpeningStatus', () => {
  const t = (key: string, named?: Record<string, unknown>) =>
    named ? `${key} ${JSON.stringify(named)}` : key

  it('says an open place is open and when it closes', () => {
    expect(describeOpeningStatus({ isOpen: true, state: 'open', closesAt: '17:00' }, t)).toEqual({
      text: 'place.hours.openNow',
      detail: 'place.hours.closesAt {"time":"5 PM"}',
    })
  })

  it('names the day only when the next opening is not today', () => {
    expect(describeOpeningStatus({ isOpen: false, state: 'opensLater', opensAt: '09:30' }, t).text)
      .toBe('place.hours.opensAt {"time":"9:30 AM"}')
    expect(describeOpeningStatus({ isOpen: false, state: 'opensLater', opensAt: '09:00', opensDay: 1 }, t).text)
      .toBe('place.hours.opensDay {"day":"place.hours.days.1","time":"9 AM"}')
  })

  it('phrases the states that need no clock', () => {
    expect(describeOpeningStatus({ isOpen: true, state: 'open24_7' }, t).text).toBe('place.hours.open247')
    expect(describeOpeningStatus({ isOpen: false, state: 'permanentlyClosed' }, t).text)
      .toBe('place.hours.permanentlyClosed')
  })

  it('joins text and detail into one line', () => {
    expect(openingStatusLine({ text: 'Open now', detail: 'Closes 5 PM' })).toBe('Open now · Closes 5 PM')
    expect(openingStatusLine({ text: 'Closed', detail: null })).toBe('Closed')
  })
})
