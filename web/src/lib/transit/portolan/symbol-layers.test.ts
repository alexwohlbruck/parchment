import { describe, expect, test } from 'vitest'
import { ISOLATION_WIDTH } from './isolation'
import { bulletRowImage, markerSize, symbolLayers, type SymbolLayerOptions } from './symbol-layers'

const options: SymbolLayerOptions = {
  source: 'portolan-stations',
  mapbox: false,
  anchorOffsets: true,
  labelFont: ['Noto Sans Bold'],
  labelPaint: { 'text-color': '#283043', 'text-halo-color': '#fff', 'text-halo-width': 1.2 },
}
const byId = (layers: any[], id: string) => layers.find(l => l.id === id)

describe('symbolLayers', () => {
  test('stacks dots, bullets, line names, then station names', () => {
    expect(symbolLayers(options).map(l => l.id)).toEqual([
      'portolan-station-markers',
      'portolan-cats',
      'portolan-cat-text',
      'portolan-station-labels',
      'portolan-station-labels-hi',
    ])
  })

  test('leaves the riding bullets out when the engine cannot offset their anchors', () => {
    expect(symbolLayers({ ...options, anchorOffsets: false }).map(l => l.id)).toEqual([
      'portolan-station-markers',
      'portolan-station-labels',
      'portolan-station-labels-hi',
    ])
  })

  test('letters names in the basemap\'s face and paint', () => {
    const labels = byId(symbolLayers(options), 'portolan-station-labels')
    expect(labels.layout['text-font']).toEqual(['Noto Sans Bold'])
    expect(labels.paint).toEqual(options.labelPaint)
  })

  test('a line\'s name takes the line\'s colour and the basemap\'s halo', () => {
    const text = byId(symbolLayers(options), 'portolan-cat-text')
    expect(text.paint['text-color']).toEqual(['concat', '#', ['get', 'hex']])
    expect(text.paint['text-halo-color']).toBe('#fff')
  })

  test('hangs the bullet strip lower for each row the name wraps to', () => {
    const offset = byId(symbolLayers(options), 'portolan-station-labels').layout['icon-offset']
    const unranked = offset[4][5]
    const y = (rows: number) => (rows === 1 ? unranked.at(-1) : unranked[unranked.indexOf(rows) + 1])[1][1]
    expect(y(1)).toBe(18.5)
    expect(y(2)).toBe(29)
    expect(y(3)).toBeGreaterThan(y(2))
  })

  test('on Mapbox every layer takes the top slot and glows', () => {
    const layers = symbolLayers({ ...options, mapbox: true })
    expect(layers.every(l => l.slot === 'top')).toBe(true)
    expect(byId(layers, 'portolan-station-labels').paint['text-emissive-strength']).toBe(1)
    expect(byId(layers, 'portolan-station-markers').paint['icon-emissive-strength']).toBe(1)
  })
})

describe('markerSize', () => {
  test('grows with the wider line once the stops are narrowed to', () => {
    expect(markerSize(false)).toEqual(['interpolate', ['linear'], ['zoom'], 11, 0.38, 12, 0.5, 14, 1])
    expect(markerSize(true).at(-1)).toBe(ISOLATION_WIDTH)
  })
})

describe('bulletRowImage', () => {
  test('waits for room in the network view and shows at once when narrowed', () => {
    expect(bulletRowImage(false)[3]).toBe(13.5)
    expect(bulletRowImage(true)[3]).toBe(0)
  })
})
