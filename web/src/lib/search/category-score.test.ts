import { describe, expect, test } from 'vitest'
import type { CategoryResult } from '@/types/search.types'
import { scoreCategory } from './category-score'

function category(overrides: Partial<CategoryResult> = {}): CategoryResult {
  return {
    id: 'amenity/restaurant',
    type: 'category',
    name: 'Restaurant',
    tags: { amenity: 'restaurant' },
    geometry: ['point'],
    searchable: true,
    ...overrides,
  }
}

describe('scoreCategory', () => {
  test('ranks an exact name above a prefix above a substring', () => {
    const exact = scoreCategory(category(), 'restaurant')
    const prefix = scoreCategory(category(), 'rest')
    const inside = scoreCategory(category(), 'aura')
    expect(exact).toBe(1040)
    expect(prefix).toBe(540)
    expect(inside).toBe(140)
  })

  test('matches a plural through the normalised term at a lower score', () => {
    expect(scoreCategory(category(), 'restaurants')).toBe(990)
  })

  test('scores an exact alias below an exact name', () => {
    const cafe = category({ id: 'amenity/cafe', name: 'Cafe', aliases: ['Coffee Shop'] })
    expect(scoreCategory(cafe, 'coffee shop')).toBe(846)
  })

  test('matches a tag value with underscores read as spaces', () => {
    const food = category({ name: 'Takeaway', tags: { amenity: 'fast_food' } })
    expect(scoreCategory(food, 'fast food')).toBe(192)
  })

  test('falls back to word overlap when words are reordered', () => {
    const rack = category({ name: 'Bicycle Parking', tags: {} })
    expect(scoreCategory(rack, 'parking bicycle')).toBe(95)
  })

  test('returns 0 when nothing matches', () => {
    expect(scoreCategory(category(), 'zebra')).toBe(0)
  })
})
