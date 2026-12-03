import { describe, expect, test } from 'vitest'
import dayjs from 'dayjs'
import { tickIntervalsFor, timeAxisTicks } from '@/lib/directions/trip-time-axis'

describe('tickIntervalsFor', () => {
  test('ticks in seconds for short views and minutes for long ones', () => {
    expect(tickIntervalsFor(2)).toEqual({ tickSec: 10, labelSec: 30 })
    expect(tickIntervalsFor(8)).toEqual({ tickSec: 30, labelSec: 60 })
    expect(tickIntervalsFor(15)).toEqual({ tick: 1, label: 2 })
    expect(tickIntervalsFor(60)).toEqual({ tick: 5, label: 10 })
    expect(tickIntervalsFor(181)).toEqual({ tick: 15, label: 60 })
  })
})

describe('timeAxisTicks', () => {
  const start = dayjs('2026-06-12T10:03:20')

  test('minute ticks land on round times at their pixel offset', () => {
    const ticks = timeAxisTicks(start, 20, 6, { tick: 5, label: 10 })
    expect(ticks.map(t => Math.round(t.position))).toEqual([10, 40, 70, 100])
    expect(ticks.map(t => t.isLabel)).toEqual([false, true, false, true])
  })

  test('second ticks start at the first round second after the start', () => {
    const ticks = timeAxisTicks(start, 1, 60, { tickSec: 15, labelSec: 60 })
    expect(ticks.map(t => Math.round(t.position))).toEqual([10, 25, 40, 55])
    expect(ticks.map(t => t.isLabel)).toEqual([false, false, true, false])
  })

  test('a tick exactly at the end of the view is included', () => {
    const ticks = timeAxisTicks(dayjs('2026-06-12T10:00:00'), 10, 1, { tick: 5, label: 10 })
    expect(ticks.map(t => t.position)).toEqual([0, 5, 10])
  })
})
