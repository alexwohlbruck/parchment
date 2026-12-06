import { describe, expect, it } from 'vitest'
import { classBreaks } from './classify'

const skewed = [1, 2, 2, 3, 3, 3, 4, 5, 50, 60, 70, 1000]

describe('classBreaks', () => {
  it('splits equal intervals across the range', () => {
    expect(classBreaks([0, 10, 20, 100], 'equal', 4)).toEqual([0, 25, 50, 75, 100])
  })

  it('puts the same number of values in each quantile', () => {
    const values = Array.from({ length: 100 }, (_, i) => i)
    expect(classBreaks(values, 'quantile', 4)).toEqual([0, 25, 50, 75, 99])
  })

  it('finds the natural gaps with jenks', () => {
    expect(classBreaks(skewed, 'jenks', 3)).toEqual([1, 50, 1000, 1000])
  })

  it('merges classes that ties make identical', () => {
    expect(classBreaks([1, 1, 1, 1, 1, 1, 2, 3], 'quantile', 5)).toEqual([1, 2, 3])
  })

  it('returns a single class for a constant column', () => {
    expect(classBreaks([7, 7, 7], 'jenks', 5)).toEqual([7, 7])
  })

  it('ignores non-finite values and returns nothing for an empty column', () => {
    expect(classBreaks([NaN, Infinity], 'equal', 3)).toEqual([])
    expect(classBreaks([0, NaN, 10], 'equal', 2)).toEqual([0, 5, 10])
  })
})
