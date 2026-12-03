import { describe, it, expect } from 'vitest'
import { collectionPickerOrder } from './collection-order'

const rows = [
  { id: 'old', updatedAt: '2026-01-01T00:00:00Z' },
  { id: 'new', updatedAt: '2026-03-01T00:00:00Z' },
  { id: 'mid', updatedAt: '2026-02-01T00:00:00Z' },
]
const ids = (order: Map<string, number>) =>
  [...order.entries()].sort((a, b) => a[1] - b[1]).map(([id]) => id)

describe('collectionPickerOrder', () => {
  it('lists the most recently updated first', () => {
    expect(ids(collectionPickerOrder(rows, null))).toEqual([
      'new',
      'mid',
      'old',
    ])
  })

  it('pins the last-saved collection to the top', () => {
    expect(ids(collectionPickerOrder(rows, 'old'))).toEqual([
      'old',
      'new',
      'mid',
    ])
  })

  it('leaves the input alone', () => {
    collectionPickerOrder(rows, 'old')
    expect(rows.map(r => r.id)).toEqual(['old', 'new', 'mid'])
  })
})
