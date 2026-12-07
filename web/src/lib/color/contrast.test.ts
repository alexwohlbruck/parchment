import { describe, expect, it } from 'vitest'
import { contrastRatio, relativeLuminance } from '@/lib/color/contrast'

describe('contrastRatio', () => {
  it('spans 1 to 21 from identical colours to black on white', () => {
    expect(contrastRatio('#777777', '#777777')).toBe(1)
    expect(contrastRatio('#000000', '#ffffff')).toBeCloseTo(21, 5)
  })

  it('is symmetric', () => {
    expect(contrastRatio('#dc2626', '#ffffff')).toBe(contrastRatio('#ffffff', '#dc2626'))
  })

  it('matches published WCAG values', () => {
    expect(contrastRatio('#767676', '#ffffff')).toBeCloseTo(4.54, 2)
    expect(contrastRatio('#0000ff', '#ffffff')).toBeCloseTo(8.59, 2)
  })

  it('weights green above red above blue', () => {
    expect(relativeLuminance('#00ff00')).toBeGreaterThan(relativeLuminance('#ff0000'))
    expect(relativeLuminance('#ff0000')).toBeGreaterThan(relativeLuminance('#0000ff'))
  })
})
