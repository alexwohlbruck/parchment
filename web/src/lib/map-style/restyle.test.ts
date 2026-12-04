import { describe, expect, test } from 'vitest'
import type { StyleSpecification } from 'maplibre-gl'
import { buildMapStyle } from './build'
import { layerChanges, styleChanges } from './restyle'

const style = (layers: any[], extra: Partial<StyleSpecification> = {}) =>
  ({ version: 8, sources: {}, layers, ...extra }) as StyleSpecification

describe('styleChanges', () => {
  test('a theme switch is property writes on the same layers', () => {
    const options = { tileServerUrl: 'https://tiles', mapStyle: undefined as any, poiStyle: 'badge' as const, hdRoads: true, categoryColors: undefined as any, decks: true }
    const light = buildMapStyle({ ...options, theme: 'light' })
    const dark = buildMapStyle({ ...options, theme: 'dark' })
    const changes = styleChanges(light, dark)!
    expect(changes).not.toBeNull()
    expect(changes.properties.length).toBeGreaterThan(0)
    expect(changes.sky).toEqual({ value: dark.sky })
  })

  test('collects only the values that differ', () => {
    const from = style([{ id: 'a', type: 'background', paint: { 'background-color': '#fff', 'background-opacity': 1 } }])
    const to = style([{ id: 'a', type: 'background', paint: { 'background-color': '#000', 'background-opacity': 1 } }])
    expect(styleChanges(from, to)).toEqual({
      properties: [{ layer: 'a', kind: 'paint', name: 'background-color', value: '#000' }],
    })
  })

  test('refuses what a property write cannot reach', () => {
    const base = { id: 'a', type: 'line', source: 's', paint: {} }
    const from = style([base])
    expect(styleChanges(from, style([{ ...base, filter: ['==', 'x', 1] }]))).toBeNull()
    expect(styleChanges(from, style([base, { ...base, id: 'b' }]))).toBeNull()
    expect(styleChanges(from, style([{ ...base, layout: { visibility: 'none' } }]))).toBeNull()
    expect(styleChanges(from, style([base], { sprite: '/other' }))).toBeNull()
  })
})

describe('layerChanges', () => {
  test('clears a removed value and leaves visibility alone', () => {
    const changes = layerChanges(
      { id: 'a', paint: { 'line-color': 'red', 'line-blur': 1 }, layout: { visibility: 'none' } },
      { id: 'a', paint: { 'line-color': 'red' }, layout: { visibility: 'visible' } },
    )
    expect(changes).toEqual([{ layer: 'a', kind: 'paint', name: 'line-blur', value: undefined }])
  })
})
