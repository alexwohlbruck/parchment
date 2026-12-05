import { describe, it, expect } from 'vitest'
import { LIBRARY_COMPARATORS, nextSort, sortItems } from '@/lib/library/library-sort'

const items = [
  { name: 'Bravo', createdAt: '2026-01-02', updatedAt: '2026-03-01' },
  { name: 'alpha', createdAt: '2026-01-03', updatedAt: '2026-02-01' },
  { name: null, createdAt: '2026-01-01', updatedAt: '2026-04-01' },
]

describe('sortItems', () => {
  it('sorts by name with missing names first', () => {
    expect(sortItems(items, LIBRARY_COMPARATORS.name, 'asc').map(i => i.name))
      .toEqual([null, 'alpha', 'Bravo'])
  })

  it('sorts dates newest first when descending', () => {
    expect(sortItems(items, LIBRARY_COMPARATORS.updatedAt, 'desc').map(i => i.updatedAt))
      .toEqual(['2026-04-01', '2026-03-01', '2026-02-01'])
  })

  it('leaves the input untouched', () => {
    const before = [...items]
    sortItems(items, LIBRARY_COMPARATORS.createdAt, 'asc')
    expect(items).toEqual(before)
  })
})

describe('nextSort', () => {
  it('flips the order when the same field is picked again', () => {
    expect(nextSort({ by: 'name', order: 'asc' }, 'name')).toEqual({ by: 'name', order: 'desc' })
  })

  it('starts names A–Z and everything else newest first', () => {
    expect(nextSort({ by: 'updatedAt', order: 'desc' }, 'name')).toEqual({ by: 'name', order: 'asc' })
    expect(nextSort({ by: 'name', order: 'asc' }, 'createdAt')).toEqual({ by: 'createdAt', order: 'desc' })
  })
})
