import { describe, expect, test } from 'vitest'
import { featureFilter } from '@maplibre/maplibre-gl-style-spec'
import { buildLayers, buildMapStyle } from './build'
import { CAMPUS_LABELS_LAYER, CAMPUS_STATE, campusTakeovers } from './campus-labels'
import { CAMPUS_TILES, PROMOTED_REFS } from './detail-layers'

const layers = buildLayers({ flavor: 'light' }) as any[]
const poi = layers.find(l => l.id === 'POI')
const campus = layers.find(l => l.id === CAMPUS_LABELS_LAYER)

const church = { class: 'place_of_worship', subclass: 'christian', name: 'Myers Park Presbyterian Church', rank: 2, importance: 26 }
const churchId = 9184868002

function draws(layer: any, zoom: number, feature: { id?: number; properties: Record<string, unknown> }, state: Record<string, unknown> = {}) {
  const filter = featureFilter(layer.filter, `${layer.id}.filter`, { [CAMPUS_STATE]: {}, ...state })
  return filter.filter({ zoom } as any, { type: 1, ...feature } as any, {} as any)
}

describe('campus labels', () => {
  test('a basemap place gives way from the zoom its campus label takes over', () => {
    const state = { [CAMPUS_STATE]: { [churchId]: 17 } }
    expect(draws(poi, 16, { id: churchId, properties: church }, state)).toBe(true)
    expect(draws(poi, 17, { id: churchId, properties: church }, state)).toBe(false)
  })

  test('a place with no campus label keeps drawing', () => {
    expect(draws(poi, 18, { id: churchId, properties: church })).toBe(true)
  })

  test('the campus label appears from its own zoom', () => {
    const feature = { id: churchId, properties: { name: church.name, class: church.class, label_zoom: 17 } }
    expect(draws(campus, 16, feature)).toBe(false)
    expect(draws(campus, 17, feature)).toBe(true)
  })

  test('is a larger, centred name with no icon, in the POI\'s face and ink', () => {
    expect(campus['source-layer']).toBe(CAMPUS_TILES)
    expect(campus.layout['icon-image']).toBeUndefined()
    expect(campus.layout['text-anchor']).toBe('center')
    expect(campus.layout['text-size']).toBeGreaterThan(poi.layout['text-size'])
    expect(campus.layout['text-font']).toEqual(poi.layout['text-font'])
    expect(campus.paint['text-color']).toEqual(poi.paint['text-color'])
  })

  test('sits over the POI layer, so it wins the space from places on its grounds', () => {
    expect(layers.indexOf(campus)).toBeGreaterThan(layers.indexOf(poi))
  })

  test('reads the basemap POI id as the feature id', () => {
    expect(PROMOTED_REFS[CAMPUS_TILES]).toBe('poi_id')
  })

  test('the style starts with nothing taken over', () => {
    const style = buildMapStyle({ tileServerUrl: 'https://example.test/tiles', theme: 'light' } as any)
    expect((style as any).state[CAMPUS_STATE]).toEqual({ default: {} })
  })

  test('takeovers map each feature id to its zoom', () => {
    expect(campusTakeovers([
      { id: churchId, properties: { label_zoom: 17 } },
      { id: 2062883822, properties: { label_zoom: '16' } },
      { properties: { label_zoom: 15 } },
    ])).toEqual({ [churchId]: 17, 2062883822: 16 })
  })
})
