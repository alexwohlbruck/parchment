import { describe, expect, test } from 'bun:test'
import { surfaceCategory } from './osm-surface'
import { SURFACE_CATEGORIES } from '../../../types/unified-routing.types'

describe('surfaceCategory', () => {
  test.each([
    ['asphalt', 'paved_smooth'],
    ['PAVING_STONES', 'paved'],
    ['sett', 'paved_rough'],
    ['fine_gravel', 'compacted'],
    ['unpaved', 'gravel'],
    ['mud', 'dirt'],
    ['ground', 'path'],
  ] as const)('%s is %s', (surface, category) => {
    expect(surfaceCategory(surface)).toBe(category)
  })

  test('anything unmapped or missing is unknown', () => {
    for (const surface of ['missing', 'other', 'lava', '', null, undefined]) expect(surfaceCategory(surface)).toBe('unknown')
  })

  test('only ever answers with a category in the vocabulary', () => {
    for (const surface of ['asphalt', 'wood', 'sand', 'clay', 'x']) expect(SURFACE_CATEGORIES).toContain(surfaceCategory(surface))
  })
})
