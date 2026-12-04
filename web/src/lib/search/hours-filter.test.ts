import { describe, it, expect } from 'vitest'
import {
  hoursFilterLabel,
  parseHoursFilter,
  serializeHoursFilter,
  type HoursFilter,
} from '@/lib/search/hours-filter'

describe('hours filter values', () => {
  it.each<[string, HoursFilter, string]>([
    ['now', { mode: 'now' }, 'Open now'],
    ['until@22:00', { mode: 'until', time: '22:00', day: null }, 'Until 10 PM'],
    ['at@06:30', { mode: 'at', time: '06:30', day: null }, 'At 6:30 AM'],
    ['at@09:00@6', { mode: 'at', time: '09:00', day: 6 }, 'Sat at 9 AM'],
    ['until@00:00@5', { mode: 'until', time: '00:00', day: 5 }, 'Fri until 12 AM'],
  ])('round-trips %s', (raw, filter, label) => {
    expect(parseHoursFilter(raw)).toEqual(filter)
    expect(serializeHoursFilter(filter)).toBe(raw)
    expect(hoursFilterLabel(filter)).toBe(label)
  })

  it.each(['', '1', 'until', 'until@25:00', 'at@9:00', 'at@09:00@7', null, true])(
    'rejects %p',
    raw => expect(parseHoursFilter(raw)).toBeNull(),
  )
})
