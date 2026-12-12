import { describe, expect, it } from 'vitest'
import type { StyleSpecification } from 'maplibre-gl'
import { scaleValue, watchBackground, watchStyle } from './watch-style'

describe('scaleValue', () => {
  it('scales a constant', () => {
    expect(scaleValue(10, 1.5)).toBe(15)
  })

  it('scales the outputs of a zoom curve but not its stops', () => {
    expect(scaleValue(['interpolate', ['linear'], ['zoom'], 10, 2, 16, 8], 2)).toEqual(['interpolate', ['linear'], ['zoom'], 10, 4, 16, 16])
    expect(scaleValue(['step', ['zoom'], 1, 14, 3], 2)).toEqual(['step', ['zoom'], 2, 14, 6])
  })

  it('multiplies data expressions, including those inside a zoom curve', () => {
    const byClass = ['match', ['get', 'class'], 'motorway', 4, 2]
    expect(scaleValue(byClass, 2)).toEqual(['*', byClass, 2])
    expect(scaleValue(['interpolate', ['linear'], ['zoom'], 10, byClass], 2)).toEqual(['interpolate', ['linear'], ['zoom'], 10, ['*', byClass, 2]])
  })

  it('scales legacy stop functions', () => {
    expect(scaleValue({ base: 1.2, stops: [[14, 1], [18, 4]] }, 2)).toEqual({ base: 1.2, stops: [[14, 2], [18, 8]] })
  })
})

describe('watchStyle', () => {
  const style = {
    version: 8,
    sky: {},
    terrain: { source: 'dem' },
    projection: { type: 'globe' },
    sources: { openmaptiles: { type: 'vector' }, landmarks: { type: 'vector' }, globe: { type: 'vector' }, indoor: { type: 'vector' } },
    layers: [
      { id: 'bg', type: 'background' },
      { id: 'road', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', paint: { 'line-width': 4 } },
      { id: 'river', type: 'line', source: 'openmaptiles', 'source-layer': 'waterway', paint: { 'line-width': 4 } },
      { id: '3d', type: 'fill-extrusion', source: 'openmaptiles', 'source-layer': 'building' },
      { id: 'landmark', type: 'symbol', source: 'landmarks' },
      { id: 'room', type: 'fill', source: 'indoor' },
      { id: 'label', type: 'symbol', source: 'openmaptiles', 'source-layer': 'place', layout: { 'text-size': 12 } },
    ],
  } as unknown as StyleSpecification
  const watch = watchStyle(style, 'Parchment watch dark')

  it('is flat', () => {
    expect(watch).not.toHaveProperty('sky')
    expect(watch).not.toHaveProperty('terrain')
    expect(watch).not.toHaveProperty('projection')
    expect(Object.keys(watch.sources)).toEqual(['openmaptiles'])
    expect(watch.layers.map(l => l.id)).toEqual(['bg', 'road', 'river', 'label'])
  })

  it('widens roads and enlarges labels, leaving other lines alone', () => {
    const [, road, river, label] = watch.layers as any[]
    expect(road.paint['line-width']).toBeCloseTo(4.6)
    expect(river.paint['line-width']).toBe(4)
    expect(label.layout['text-size']).toBeCloseTo(13.8)
    expect(label.layout['icon-size']).toBeCloseTo(1.15)
  })

  it('keeps labels off tile edges, so none is cut at a seam', () => {
    expect((watch.layers as any[]).find(l => l.id === 'label').layout['symbol-avoid-edges']).toBe(true)
  })
})

describe('watchBackground', () => {
  const withBackground = (color: unknown) => ({ layers: [{ id: 'bg', type: 'background', paint: { 'background-color': color } }] }) as unknown as StyleSpecification

  it('reads a constant or the last stop as hex', () => {
    expect(watchBackground(withBackground('hsl(0, 0%, 100%)'))).toBe('#ffffff')
    expect(watchBackground(withBackground({ stops: [[6, 'hsl(0, 0%, 100%)'], [14, '#000000']] }))).toBe('#000000')
  })

  it('is null without a readable background', () => {
    expect(watchBackground(withBackground(['get', 'x']))).toBeNull()
  })
})
