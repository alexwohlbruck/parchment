import { describe, expect, test } from 'vitest'
import { appearanceGroupVisibility, CYCLING_GROUP_ID, hexAppearances, LAYER_APPEARANCES, resolveAppearance } from './layer-appearances'

describe('layer appearances', () => {
  test('falls back to the first appearance for an unknown or missing choice', () => {
    expect(resolveAppearance(CYCLING_GROUP_ID, undefined)?.id).toBe('infrastructure')
    expect(resolveAppearance(CYCLING_GROUP_ID, 'gone')?.id).toBe('infrastructure')
    expect(resolveAppearance(CYCLING_GROUP_ID, 'suitability')?.id).toBe('suitability')
    expect(resolveAppearance('default:group:terrain', undefined)).toBeUndefined()
  })

  test('shows only the chosen appearance, and nothing while the layer is off', () => {
    const suitability = resolveAppearance(CYCLING_GROUP_ID, 'suitability')!
    const on = appearanceGroupVisibility(CYCLING_GROUP_ID, true, suitability)
    expect(on.get('default:group:bike-suitability')).toBe(true)
    expect(on.get(`${CYCLING_GROUP_ID}:cycleways`)).toBe(false)
    const off = appearanceGroupVisibility(CYCLING_GROUP_ID, false, suitability)
    expect([...off.values()].every(v => !v)).toBe(true)
  })

  test('resolves every swatch and legend colour to hex, keeping the rest', () => {
    const resolved = hexAppearances()
    const colors = Object.values(resolved).flatMap(options =>
      options.flatMap(a => [...a.swatch.map(s => s.color), ...(a.legend?.colors ?? [])]),
    )
    expect(colors.every(c => /^#[0-9a-f]{6}$/i.test(c))).toBe(true)
    const infrastructure = resolved[CYCLING_GROUP_ID][0]
    expect(infrastructure.swatch[1]).toEqual({ color: '#45ba8f', dash: '5 3' })
    expect(infrastructure.groupIds).toEqual(LAYER_APPEARANCES[CYCLING_GROUP_ID][0].groupIds)
  })

  test('refuses a colour it cannot resolve', () => {
    expect(() => hexAppearances({ x: [{ id: 'a', name: 'a', swatch: [{ color: 'oklch(0.5 0.1 20)' }] }] })).toThrow()
  })
})
