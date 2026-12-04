import { describe, expect, test } from 'vitest'
import { cacheKey, dayRange, statsRangeFor } from './timeline-range'

describe('dayRange', () => {
  test('spans the local day that holds the date', () => {
    const range = dayRange(new Date(2026, 2, 10, 15, 30))
    expect(range.mode).toBe('day')
    expect(range.start).toEqual(new Date(2026, 2, 10, 0, 0, 0, 0))
    expect(range.end).toEqual(new Date(2026, 2, 10, 23, 59, 59, 999))
  })
})

describe('statsRangeFor', () => {
  test('widens a single day to 14 days either side', () => {
    const stats = statsRangeFor(dayRange(new Date(2026, 2, 15)))
    expect(stats.start).toEqual(new Date(2026, 2, 1, 0, 0, 0, 0))
    expect(stats.end).toEqual(new Date(2026, 2, 29, 23, 59, 59, 999))
  })

  test('keeps a range already wider than the chart window', () => {
    const range = {
      start: new Date(2026, 0, 1),
      end: new Date(2026, 2, 1),
      mode: 'range' as const,
    }
    expect(statsRangeFor(range)).toBe(range)
  })
})

describe('cacheKey', () => {
  test('differs when either bound differs', () => {
    const a = dayRange(new Date(2026, 2, 10))
    const b = dayRange(new Date(2026, 2, 11))
    expect(cacheKey(a)).toBe(cacheKey(dayRange(new Date(2026, 2, 10, 9))))
    expect(cacheKey(a)).not.toBe(cacheKey(b))
  })
})
