import { describe, expect, test } from 'vitest'
import { featureFilter, createExpression } from '@maplibre/maplibre-gl-style-spec'
import { MAP_STYLE_IDS } from '@/types/map.types'
import { buildLayers, buildMapStyle } from './build'
import { CAMPUS_AREAS_LAYER, CAMPUS_LABELS_LAYER, CAMPUS_STATE, campusTakeovers, firstVisibleZoom } from './campus-labels'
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

  test('is the POI\'s badge over its name, in the POI\'s face and ink', () => {
    expect(campus['source-layer']).toBe(CAMPUS_TILES)
    expect(campus.layout['icon-image']).toEqual(poi.layout['icon-image'])
    expect(campus.paint['icon-opacity']).toBe(1)
    expect(campus.layout['text-anchor']).toBe('top')
    expect(campus.layout['text-font']).toEqual(poi.layout['text-font'])
    expect(campus.paint['text-color']).toEqual(poi.paint['text-color'])
  })

  test('sits over the POI layer, so it wins the space from places on its grounds', () => {
    expect(layers.indexOf(campus)).toBeGreaterThan(layers.indexOf(poi))
  })

  test('reads the basemap POI id as the feature id', () => {
    expect(PROMOTED_REFS[CAMPUS_TILES]).toBe('poi_id')
  })

  test('asks for detail tiles past the caches that predate campus labels', () => {
    const style = buildMapStyle({ tileServerUrl: 'https://example.test/tiles', theme: 'light' } as any) as any
    expect(style.sources.detail.tiles[0]).toContain('campus=1')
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

  test('take over from wherever the basemap would already draw the place, but not before campus tiles exist', () => {
    const features = [{ id: churchId, properties: { label_zoom: 17 } }, { id: 1, properties: { label_zoom: 16 } }]
    expect(campusTakeovers(features, { [churchId]: 15, 1: 11 })).toEqual({ [churchId]: 15, 1: 13 })
  })

  test('the campus label draws from the zoom it takes over, at the same point at every zoom after', () => {
    const feature = { id: churchId, properties: { name: church.name, class: church.class, label_zoom: 17 } }
    const state = { [CAMPUS_STATE]: { [churchId]: 15 } }
    expect(draws(campus, 14, feature, state)).toBe(false)
    expect(draws(campus, 15, feature, state)).toBe(true)
  })

  test('the name is POI-sized until the grounds read as an area', () => {
    const size = createExpression(campus.layout['text-size'], { type: 'number', 'property-type': 'data-driven', expression: { interpolated: true, parameters: ['zoom', 'feature'] } } as any)
    if (size.result !== 'success') throw new Error(JSON.stringify(size.value))
    const at = (zoom: number) => size.value.evaluate({ zoom } as any, { type: 1, properties: { label_zoom: 17 } } as any)
    expect(at(15)).toBe(poi.layout['text-size'])
    expect(at(17)).toBeGreaterThan(poi.layout['text-size'])
  })

  test('a place first draws at the first zoom its POI layer shows it', () => {
    const opacities = [poi.paint['icon-opacity'], poi.paint['text-opacity']]
    const school = { id: 1, properties: { class: 'college', subclass: 'university', name: 'Queens University', importance: 40 } }
    expect(firstVisibleZoom(opacities, school, 0, 18)).toBe(14)
    expect(firstVisibleZoom(opacities, { id: 2, properties: { class: 'college', importance: 60 } }, 0, 18)).toBe(12)
  })
})

describe('campus areas', () => {
  const tint = (layers: any[], cls: string, property: string) => {
    const area = layers.find(l => l.id === CAMPUS_AREAS_LAYER)
    const value = area.paint[property]
    const expr = createExpression(value, { type: property === 'fill-color' ? 'color' : 'number', 'property-type': 'data-driven', expression: { interpolated: true, parameters: ['zoom', 'feature'] } } as any)
    if (expr.result !== 'success') throw new Error(JSON.stringify(expr.value))
    return expr.value.evaluate({ zoom: 16 } as any, { type: 3, properties: { class: cls } } as any)
  }
  const land = (layers: any[], id: string) => layers.find(l => l.id === id).paint['fill-color']

  test.each(MAP_STYLE_IDS.flatMap(style => (['light', 'dark'] as const).map(flavor => [style, flavor])))(
    'wear %s %s\'s own land colours, a hospital its hospital fill and a school its school fill',
    (mapStyle, flavor) => {
      const themed = buildLayers({ flavor, mapStyle } as any) as any[]
      expect(JSON.stringify(themed.find(l => l.id === CAMPUS_AREAS_LAYER).paint)).not.toContain('@')
      expect(tint(themed, 'hospital', 'fill-color').toString()).toBe(tint([{ id: CAMPUS_AREAS_LAYER, paint: { 'fill-color': land(themed, 'Hospital') } }], 'x', 'fill-color').toString())
      expect(tint(themed, 'university', 'fill-color').toString()).toBe(tint([{ id: CAMPUS_AREAS_LAYER, paint: { 'fill-color': land(themed, 'School') } }], 'x', 'fill-color').toString())
    },
  )

  test('other grounds take only a faint wash', () => {
    expect(tint(layers, 'place_of_worship', 'fill-opacity')).toBeLessThan(0.1)
    expect(tint(layers, 'hospital', 'fill-opacity')).toBe(1)
  })

  test('sits under the land cover, so a park\'s woods and lawns still show', () => {
    const at = layers.findIndex(l => l.id === CAMPUS_AREAS_LAYER)
    expect(at).toBeLessThan(layers.findIndex(l => l['source-layer'] === 'landcover'))
    expect(at).toBeGreaterThan(layers.findIndex(l => l.id === 'Residential'))
  })
})
