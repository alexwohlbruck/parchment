import { describe, test, expect } from 'bun:test'
import { resolveNearbyCategories } from './nearby-categories'

const airport = { icon: { presetId: 'aeroway/aerodrome' }, amenities: {}, externalIds: {} } as any

describe('resolveNearbyCategories', () => {
  test('uses the looked-up preset for name and icon', () => {
    const known = { id: 'x', name: 'Known', iconName: 'star', iconPack: 'lucide' as const, iconCategory: 'store' }
    const resolved = resolveNearbyCategories(airport, () => known)
    expect(resolved.length).toBeGreaterThan(0)
    expect(resolved[0]).toEqual({
      presetId: 'x', name: 'Known', icon: 'star', iconPack: 'lucide', iconCategory: 'store',
    })
  })

  test('falls back to a name built from the preset id when the lookup has none', () => {
    const resolved = resolveNearbyCategories(airport, () => null)
    expect(resolved.length).toBeGreaterThan(0)
    for (const category of resolved) {
      expect(category.name).toBe(category.presetId.split('/').pop()!.replace(/_/g, ' '))
      expect(category.icon).toBeTruthy()
    }
  })

  test('offers nothing for a place no rule matches', () => {
    expect(resolveNearbyCategories({ amenities: {}, externalIds: {} } as any, () => null)).toEqual([])
  })
})
