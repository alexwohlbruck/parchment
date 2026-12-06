import { describe, it, expect } from 'vitest'
import en from '@/lib/i18n/en-US.json'
import es from '@/lib/i18n/es-ES.json'
import { translator } from '@/test/fixtures/guidance/nav-routes'
import {
  hoursFilterLabel,
  parseHoursFilter,
  serializeHoursFilter,
  weekdayLabel,
  type HoursFilter,
} from '@/lib/search/hours-filter'

describe('hours filter values', () => {
  const t = translator(en)

  it.each<[string, HoursFilter, string]>([
    ['now', { mode: 'now' }, 'Open now'],
    ['until@22:00', { mode: 'until', time: '22:00', day: null }, 'Until 10 PM'],
    ['at@06:30', { mode: 'at', time: '06:30', day: null }, 'At 6:30 AM'],
    ['at@09:00@6', { mode: 'at', time: '09:00', day: 6 }, 'Sat at 9 AM'],
    ['until@00:00@5', { mode: 'until', time: '00:00', day: 5 }, 'Fri until 12 AM'],
  ])('round-trips %s', (raw, filter, label) => {
    expect(parseHoursFilter(raw)).toEqual(filter)
    expect(serializeHoursFilter(filter)).toBe(raw)
    expect(hoursFilterLabel(filter, t, 'en-US')).toBe(label)
  })

  it.each(['', '1', 'until', 'until@25:00', 'at@9:00', 'at@09:00@7', null, true])(
    'rejects %p',
    raw => expect(parseHoursFilter(raw)).toBeNull(),
  )

  it('labels in the reader’s language', () => {
    expect(hoursFilterLabel({ mode: 'at', time: '09:00', day: 6 }, translator(es), 'es-ES')).toBe('sáb a las 9 AM')
  })
})

describe('weekdayLabel', () => {
  it('names each day from Sunday', () => {
    expect([0, 1, 2, 3, 4, 5, 6].map(day => weekdayLabel(day, 'en-US'))).toEqual(['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'])
  })
})
