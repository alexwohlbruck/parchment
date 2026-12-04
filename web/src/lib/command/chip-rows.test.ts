import { describe, it, expect } from 'vitest'
import { chipRows } from './chip-rows'

describe('chipRows', () => {
  it('keeps one or two chips on a single row', () => {
    expect(chipRows([])).toEqual([[]])
    expect(chipRows([1, 2])).toEqual([[1, 2]])
  })

  it('deals more than two alternately across two rows', () => {
    expect(chipRows([1, 2, 3, 4, 5])).toEqual([
      [1, 3, 5],
      [2, 4],
    ])
  })
})
