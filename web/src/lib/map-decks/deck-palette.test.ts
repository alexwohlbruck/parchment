import { describe, expect, test } from 'vitest'
import { colorRgb } from './deck-palette'

describe('colorRgb', () => {
  test('reads a basemap token as rgb', () => {
    expect(colorRgb('hsl(0, 0%, 100%)')).toEqual([1, 1, 1])
    colorRgb('hsl(120, 100%, 25%)').forEach((v, i) => expect(v).toBeCloseTo([0, 0.5, 0][i], 2))
  })

  test('reads a custom style’s hex', () => {
    expect(colorRgb('#ff8000')).toEqual([1, 128 / 255, 0])
  })
})
