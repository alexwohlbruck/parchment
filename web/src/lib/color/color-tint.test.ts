import { describe, it, expect } from 'vitest'
import { getCustomColorTint } from '@/lib/color/color-tint'
import { hexToHsl } from '@/lib/color/color-convert'
import { contrastRatio } from '@/lib/color/contrast'

// Every colour the category palette ships, in both schemes.
const CATEGORY_COLORS = [
  ['food_and_drink', '#FF9933', '#FBCB6A'],
  ['education', 'hsl(30, 50%, 38%)', 'hsl(30, 50%, 70%)'],
  ['medical', 'hsl(0, 90%, 60%)', 'hsl(0, 70%, 70%)'],
  ['sport_and_leisure', 'hsl(190, 75%, 38%)', 'hsl(190, 60%, 70%)'],
  ['store', 'hsl(210, 75%, 53%)', 'hsl(210, 70%, 75%)'],
  ['arts_and_entertainment', 'hsl(320, 85%, 60%)', 'hsl(320, 70%, 75%)'],
  ['commercial_services', 'hsl(250, 75%, 60%)', 'hsl(260, 70%, 75%)'],
  ['park', 'hsl(110, 70%, 28%)', 'hsl(110, 55%, 65%)'],
  ['default', 'hsl(210, 20%, 43%)', 'hsl(210, 20%, 70%)'],
] as const

describe('getCustomColorTint', () => {
  it('accepts both colour notations the palette emits', () => {
    expect(getCustomColorTint('#FF9933', 'solid', false)).not.toBeNull()
    expect(getCustomColorTint('hsl(210, 75%, 53%)', 'solid', false)).not.toBeNull()
  })

  it('returns null for a colour it cannot parse, so callers can fall back', () => {
    expect(getCustomColorTint('rebeccapurple', 'solid', false)).toBeNull()
    expect(getCustomColorTint('', 'solid', false)).toBeNull()
  })

  it('keeps the source hue — a tint, not a recolour', () => {
    const source = hexToHsl('#1975d8')
    const tint = getCustomColorTint('#1975d8', 'solid', false)!
    // A couple of degrees of drift is 8-bit hex quantisation on the round trip.
    expect(Math.abs(hexToHsl(tint.background!).h - source.h)).toBeLessThan(2)
    expect(Math.abs(hexToHsl(tint.foreground).h - source.h)).toBeLessThan(2)
  })

  it('gives a light background and dark glyph, inverting in dark mode', () => {
    const light = getCustomColorTint('hsl(210, 75%, 53%)', 'solid', false)!
    const dark = getCustomColorTint('hsl(210, 70%, 75%)', 'solid', true)!

    expect(hexToHsl(light.background!).l).toBeGreaterThan(
      hexToHsl(light.foreground).l,
    )
    expect(hexToHsl(dark.background!).l).toBeLessThan(
      hexToHsl(dark.foreground).l,
    )
  })

  it('normalises wildly different source lightnesses onto one ramp', () => {
    // park is L 28, store is L 53 — the tinted backgrounds should still match.
    const park = getCustomColorTint('hsl(110, 70%, 28%)', 'solid', false)!
    const store = getCustomColorTint('hsl(210, 75%, 53%)', 'solid', false)!
    expect(hexToHsl(park.background!).l).toBeCloseTo(
      hexToHsl(store.background!).l,
      0,
    )
  })

  it('leaves the ghost background to the caller', () => {
    const tint = getCustomColorTint('#FF9933', 'ghost', false)!
    expect(tint.background).toBeNull()
    expect(tint.foreground).toMatch(/^#[0-9a-f]{6}$/)
  })

  it.each(CATEGORY_COLORS)(
    '%s clears the 3:1 non-text contrast floor in both schemes',
    (_id, lightColor, darkColor) => {
      const light = getCustomColorTint(lightColor, 'solid', false)!
      const dark = getCustomColorTint(darkColor, 'solid', true)!
      expect(contrastRatio(light.background!, light.foreground)).toBeGreaterThan(3)
      expect(contrastRatio(dark.background!, dark.foreground)).toBeGreaterThan(3)
    },
  )
})
