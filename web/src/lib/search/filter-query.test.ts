import { describe, it, expect, vi } from 'vitest'

vi.mock('@/lib/search/search-filters', () => ({ HOURS_FILTER_ID: 'hours' }))

import { filtersToQuery, parseFilterParam } from './filter-query'

const defs = [
  { id: 'wifi', type: 'toggle', defaultValue: false },
  { id: 'cuisine', type: 'multi-select', defaultValue: [] },
  { id: 'hours', type: 'select', defaultValue: 'any' },
] as never[]

describe('filtersToQuery', () => {
  it('leaves out the default sort and untouched filters', () => {
    expect(
      filtersToQuery(
        defs,
        { wifi: false, cuisine: [], hours: 'any' },
        'relevance',
      ),
    ).toEqual({})
    expect(filtersToQuery(defs, { cuisine: null }, 'relevance')).toEqual({})
  })

  it('writes each kind of filter in its own form', () => {
    expect(
      filtersToQuery(
        defs,
        { wifi: true, cuisine: ['thai', 'pizza'], hours: 'now' },
        'distance',
      ),
    ).toEqual({
      sort: 'distance',
      'f.wifi': '1',
      'f.cuisine': 'thai,pizza',
      'f.hours': 'now',
    })
  })
})

describe('parseFilterParam', () => {
  it('ignores params that are not filters it knows', () => {
    expect(parseFilterParam('q', 'coffee', defs)).toBeNull()
    expect(parseFilterParam('f.unknown', '1', defs)).toBeNull()
    expect(parseFilterParam('f.wifi', ['1'], defs)).toBeNull()
  })

  it('reads a toggle from 1 or yes', () => {
    expect(parseFilterParam('f.wifi', '1', defs)).toEqual({
      id: 'wifi',
      value: true,
    })
    expect(parseFilterParam('f.wifi', 'yes', defs)).toEqual({
      id: 'wifi',
      value: true,
    })
    expect(parseFilterParam('f.wifi', '0', defs)).toEqual({
      id: 'wifi',
      value: false,
    })
  })

  it('reads a list and a single value', () => {
    expect(parseFilterParam('f.cuisine', 'thai,,pizza', defs)).toEqual({
      id: 'cuisine',
      value: ['thai', 'pizza'],
    })
    expect(parseFilterParam('f.hours', 'now', defs)).toEqual({
      id: 'hours',
      value: 'now',
    })
  })

  it('still reads the old open-now link', () => {
    expect(parseFilterParam('f.openNow', '1', [])).toEqual({
      id: 'hours',
      value: 'now',
    })
  })

  it('round-trips what filtersToQuery writes', () => {
    const filters = { wifi: true, cuisine: ['thai', 'pizza'], hours: 'now' }
    const query = filtersToQuery(defs, filters, 'relevance')
    const back = Object.fromEntries(
      Object.entries(query).map(([key, raw]) => {
        const parsed = parseFilterParam(key, raw, defs)!
        return [parsed.id, parsed.value]
      }),
    )
    expect(back).toEqual(filters)
  })
})
