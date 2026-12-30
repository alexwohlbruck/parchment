import { describe, expect, test } from 'vitest'
import { validateStyleMin } from '@maplibre/maplibre-gl-style-spec'
import type { LayerSpecification, StyleSpecification } from 'maplibre-gl'
import { CONTOURS_SOURCE, HILLSHADE_SOURCE, OUTDOORS_VARIANTS, outdoorsStyle } from './outdoors-style'

const TILES = 'https://tiles.example'

const watch: StyleSpecification = {
  version: 8,
  glyphs: 'https://fonts.example/{fontstack}/{range}.pbf',
  sources: { openmaptiles: { type: 'vector', tiles: [`${TILES}/basemap/{z}/{x}/{y}`] } },
  layers: [
    { id: 'Background', type: 'background' },
    { id: 'Wood', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover' },
    { id: 'River', type: 'line', source: 'openmaptiles', 'source-layer': 'waterway' },
    { id: 'Water', type: 'fill', source: 'openmaptiles', 'source-layer': 'water' },
    { id: 'Oneway', type: 'symbol', source: 'openmaptiles', 'source-layer': 'transportation' },
    { id: 'Road', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation' },
    { id: 'Building', type: 'fill', source: 'openmaptiles', 'source-layer': 'building' },
    { id: 'Road labels', type: 'symbol', source: 'openmaptiles', 'source-layer': 'transportation_name' },
  ] as LayerSpecification[],
}

const ids = (style: StyleSpecification) => style.layers.map(l => l.id)
const build = (unit: 'm' | 'ft' = 'm') => outdoorsStyle(watch, { name: 'Outdoors', flavor: 'light', unit, tileServerUrl: TILES })

describe('outdoorsStyle', () => {
  test('has metre and foot copies of each flavour', () => {
    expect(OUTDOORS_VARIANTS.map(v => v.key)).toEqual(['outdoors-light', 'outdoors-dark', 'outdoors-light-ft', 'outdoors-dark-ft'])
  })

  test('puts relief under the water, trails over the roads and labels with the labels', () => {
    expect(ids(build())).toEqual([
      'Background', 'Wood',
      'Hillshade', 'Contour', 'Contour index',
      'River', 'Water', 'Oneway', 'Road',
      'Trail',
      'Building',
      'Contour labels', 'Trailheads', 'Peaks',
      'Road labels',
    ])
  })

  test('reads contours and peak heights in the chosen unit', () => {
    const feet = build('ft')
    const contour = feet.layers.find(l => l.id === 'Contour') as { 'source-layer': string }
    expect(contour['source-layer']).toBe('contour_ft')
    expect(JSON.stringify(feet.layers.find(l => l.id === 'Peaks'))).toContain('ele_ft')
    expect(JSON.stringify(build('m').layers.find(l => l.id === 'Peaks'))).not.toContain('ele_ft')
  })

  test('adds the contour and relief sources beside the watch ones', () => {
    const style = build()
    expect(Object.keys(style.sources)).toEqual(['openmaptiles', CONTOURS_SOURCE, HILLSHADE_SOURCE])
    expect((style.sources[CONTOURS_SOURCE] as { tiles: string[] }).tiles[0]).toMatch(`${TILES}/contours/`)
  })

  test('is a valid style', () => {
    expect(validateStyleMin(build('ft') as never)).toEqual([])
  })
})
