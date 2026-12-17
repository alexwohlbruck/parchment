import { describe, expect, it } from 'vitest'
import { cssColorToRgba } from './rgba'

describe('cssColorToRgba', () => {
  it('reads hex in every length', () => {
    expect(cssColorToRgba('#fff')).toEqual([1, 1, 1, 1])
    expect(cssColorToRgba('#ff000080')?.[3]).toBeCloseTo(128 / 255, 6)
  })

  it('reads rgb and rgba with commas or spaces', () => {
    expect(cssColorToRgba('rgb(255, 0, 0)')).toEqual([1, 0, 0, 1])
    expect(cssColorToRgba('rgba(0 0 255 / 50%)')).toEqual([0, 0, 1, 0.5])
  })

  it('reads hsl and hsla, as the map tokens are written', () => {
    expect(cssColorToRgba('hsl(0, 100%, 50%)')).toEqual([1, 0, 0, 1])
    expect(cssColorToRgba('hsla(240, 100%, 50%, 0.2)')).toEqual([0, 0, 1, 0.2])
  })
})
