import { describe, expect, it } from 'vitest'
import type { Feature } from 'geojson'
import {
  autoColorBy,
  autoDataStyle,
  categoryColorBy,
  sizeBy,
  valueColorBy,
} from './data-style-builders'
import { CATEGORY_PALETTE, OTHER_COLOR } from './color-ramps'

function features(rows: Record<string, unknown>[]): Feature[] {
  return rows.map(properties => ({
    type: 'Feature',
    geometry: { type: 'Point', coordinates: [0, 0] },
    properties,
  }))
}

const states = features(
  ['Ohio', 'Iowa', 'Utah', 'Texas', 'Maine', 'Idaho', 'Kansas', 'Nevada'].map(
    (name, i) => ({
      name,
      id: i + 1,
      region: i % 2 ? 'West' : 'East',
      population: String((i + 1) * 1_000_000),
    }),
  ),
)

describe('autoColorBy', () => {
  it('grades by a numeric measure, reading CSV strings as numbers', () => {
    const colorBy = autoColorBy(states, 'shapes')
    expect(colorBy).toMatchObject({ kind: 'value', property: 'population' })
  })

  it('falls back to a short list of repeated values', () => {
    const rows = features(
      ['a', 'b', 'c', 'd'].map((name, i) => ({ name, kind: i % 2 ? 'cafe' : 'bar' })),
    )
    expect(autoColorBy(rows, 'points')).toMatchObject({ kind: 'category', property: 'kind' })
  })

  it('never grades by an identifier or a coordinate', () => {
    const rows = features(
      [1, 2, 3, 4, 5, 6].map(i => ({ id: i, lat: i * 1.5, name: `n${i}` })),
    )
    expect(autoColorBy(rows, 'points')).toBeNull()
  })

  it('leaves a heatmap alone', () => {
    expect(autoColorBy(states, 'heatmap')).toBeNull()
  })
})

describe('autoDataStyle', () => {
  it('makes a choropleth solid with quiet outlines', () => {
    const style = autoDataStyle(states, 'shapes', { color: '#000', size: 2, opacity: 0.35 })
    expect(style).toMatchObject({ opacity: 0.75, size: 1 })
    expect(style.colorBy?.kind).toBe('value')
  })

  it('sizes points by a measure and colours them by a category', () => {
    const style = autoDataStyle(states, 'points', { color: '#000', size: 6, opacity: 0.9 })
    expect(style.sizeBy?.property).toBe('population')
    expect(style.colorBy).toMatchObject({ kind: 'category', property: 'region' })
  })

  it('returns the base style untouched when nothing suits', () => {
    const base = { color: '#000', size: 2, opacity: 0.35 }
    expect(autoDataStyle(features([{ name: 'a' }, { name: 'b' }]), 'shapes', base)).toBe(base)
  })
})

describe('categoryColorBy', () => {
  it('colours the most common values in palette order', () => {
    const rows = features(['x', 'y', 'y', 'z', 'z', 'z'].map(v => ({ v })))
    const colorBy = categoryColorBy(rows, 'v')
    expect(colorBy.categories).toEqual([
      { value: 'z', color: CATEGORY_PALETTE[0] },
      { value: 'y', color: CATEGORY_PALETTE[1] },
      { value: 'x', color: CATEGORY_PALETTE[2] },
    ])
    expect(colorBy.otherColor).toBe(OTHER_COLOR)
  })

  it('caps the list at the palette length', () => {
    const rows = features(Array.from({ length: 20 }, (_, i) => ({ v: `v${i}` })))
    const colorBy = categoryColorBy(rows, 'v')
    expect(colorBy.categories).toHaveLength(CATEGORY_PALETTE.length)
    expect(colorBy.hasOther).toBe(true)
  })

  it('keeps colours already chosen for the same property', () => {
    const rows = features([{ v: 'a' }, { v: 'b' }])
    const first = categoryColorBy(rows, 'v')
    first.categories[1].color = '#123456'
    expect(categoryColorBy(rows, 'v', first).categories[1].color).toBe('#123456')
  })
})

describe('valueColorBy', () => {
  it('has one colour per class', () => {
    const colorBy = valueColorBy(states, 'population', { classes: 4, method: 'equal' })
    expect(colorBy.breaks).toHaveLength(5)
    expect(colorBy.colors).toHaveLength(4)
  })
})

describe('sizeBy', () => {
  it('records the data range', () => {
    expect(sizeBy(states, 'population').domain).toEqual([1_000_000, 8_000_000])
  })
})
