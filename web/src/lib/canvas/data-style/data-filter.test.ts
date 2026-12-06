import { describe, expect, it } from 'vitest'
import { categoryFilter, shownValues } from './data-filter'

const values = ['a', 'b', 'c', 'd']

describe('categoryFilter', () => {
  it('stores the hidden values when fewer are hidden', () => {
    expect(categoryFilter('k', new Set(['a', 'b', 'c']), values)).toEqual({
      kind: 'category', property: 'k', mode: 'exclude', values: ['d'],
    })
  })

  it('stores the shown values when fewer are shown', () => {
    expect(categoryFilter('k', new Set(['a']), values)).toEqual({
      kind: 'category', property: 'k', mode: 'include', values: ['a'],
    })
  })

  it('round-trips through shownValues', () => {
    for (const shown of [new Set(['a']), new Set(['a', 'b', 'c']), new Set(values)]) {
      expect(shownValues(categoryFilter('k', shown, values), values)).toEqual(shown)
    }
  })
})

describe('shownValues', () => {
  it('shows everything without a category filter', () => {
    expect(shownValues(null, values)).toEqual(new Set(values))
    expect(shownValues({ kind: 'range', property: 'k', min: 1 }, values)).toEqual(new Set(values))
  })
})
