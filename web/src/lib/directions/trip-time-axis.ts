import dayjs, { type Dayjs } from 'dayjs'
import { formatClock } from '@/lib/directions/trip-display'

export type TickIntervals =
  | { tickSec: number; labelSec: number }
  | { tick: number; label: number }

export interface TimeTick {
  time: string
  position: number
  isLabel: boolean
}

/** How often the axis ticks and labels, for the minutes it has on screen. */
export function tickIntervalsFor(viewMin: number): TickIntervals {
  if (viewMin <= 2) return { tickSec: 10, labelSec: 30 }
  if (viewMin <= 4) return { tickSec: 15, labelSec: 60 }
  if (viewMin <= 8) return { tickSec: 30, labelSec: 60 }
  if (viewMin <= 15) return { tick: 1, label: 2 }
  if (viewMin <= 30) return { tick: 2, label: 5 }
  if (viewMin <= 60) return { tick: 5, label: 10 }
  if (viewMin <= 180) return { tick: 15, label: 30 }
  return { tick: 15, label: 60 }
}

/** The axis ticks from `start` across `visibleMinutes`, on round clock times. */
export function timeAxisTicks(
  start: Dayjs,
  visibleMinutes: number,
  pxPerMinute: number,
  intervals: TickIntervals,
): TimeTick[] {
  const result: TimeTick[] = []
  const endTime = start.add(visibleMinutes, 'minute')

  if ('tickSec' in intervals) {
    const { tickSec, labelSec } = intervals
    const startSec = start.startOf('minute')
    const firstOffset = Math.ceil(startSec.diff(start, 'second', true) / tickSec) * tickSec
    let current = startSec.add(firstOffset < 0 ? 0 : firstOffset, 'second')
    while (current.isBefore(start)) current = current.add(tickSec, 'second')

    while (current.isBefore(endTime) || current.isSame(endTime)) {
      const min = current.diff(start, 'second', true) / 60
      const totalSec = current.hour() * 3600 + current.minute() * 60 + current.second()
      const isLabel = totalSec % labelSec === 0
      const showSeconds = current.second() !== 0
      result.push({
        time: current.toDate().toLocaleTimeString(undefined, {
          hour: 'numeric',
          minute: '2-digit',
          ...(showSeconds ? { second: '2-digit' } : {}),
        }),
        position: min * pxPerMinute,
        isLabel,
      })
      current = current.add(tickSec, 'second')
    }
  } else {
    const { tick, label } = intervals
    const startOfHour = dayjs(start).startOf('hour')
    const firstTickOffset = Math.ceil(startOfHour.diff(start, 'minute', true) / tick) * tick
    let current = startOfHour.add(firstTickOffset < 0 ? 0 : firstTickOffset, 'minute')
    while (current.isBefore(start)) current = current.add(tick, 'minute')

    while (current.isBefore(endTime) || current.isSame(endTime)) {
      const min = current.diff(start, 'minute', true)
      const totalMin = current.hour() * 60 + current.minute()
      result.push({
        time: formatClock(current.toDate()),
        position: min * pxPerMinute,
        isLabel: totalMin % label === 0,
      })
      current = current.add(tick, 'minute')
    }
  }
  return result
}
