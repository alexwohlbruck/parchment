import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ResselLayers } from '@/services/map/strategies/ressel-layers'
import type { ResselOverlayLook } from '@/types/ressel.types'

const square = [[[0, 0], [0, 1], [1, 1], [0, 0]]]
const area = { type: 'Feature', properties: { opacity: 0.2 }, geometry: { type: 'Polygon', coordinates: square } }

describe('ResselLayers', () => {
  const drawn = new Map<string, { look: ResselOverlayLook; data?: any; visible: boolean }>()
  let layers: ResselLayers

  beforeEach(() => {
    drawn.clear()
    layers = new ResselLayers((name, look) => {
      const state = { look, visible: true } as { look: ResselOverlayLook; data?: any; visible: boolean }
      drawn.set(name, state)
      return {
        set: data => { state.data = data },
        setLook: next => { state.look = next },
        show: visible => { state.visible = visible },
        get: key => state.data.features.find((feature: any) => String(feature.id) === key),
        remove: () => { drawn.delete(name) },
      }
    })
    layers.addSource('area', { data: area })
    layers.addLayer({ id: 'fill', type: 'fill', source: 'area', paint: { 'fill-color': '#f00', 'fill-opacity': ['get', 'opacity'] } })
    layers.addLayer({ id: 'line', type: 'line', source: 'area', layout: { 'line-cap': 'round' }, paint: { 'line-color': '#00f', 'line-width': 3, 'unknown-paint': 1 } })
  })

  it('draws an area and its outline from one source', () => {
    expect(drawn.get('fill')!.look).toEqual({ slot: 'road', order: 0, areas: { color: '#f00', opacity: ['get', 'opacity'] } })
    expect(drawn.get('line')!.look).toEqual({ slot: 'label', order: 1, lines: { color: '#00f', width: 3, cap: 'round' } })
    expect(drawn.get('fill')!.data.features[0]).toMatchObject({ id: 0, geometry: { type: 'Polygon' } })
    expect(drawn.get('line')!.data.features[0].geometry).toEqual({ type: 'MultiLineString', coordinates: square })
  })

  it('keeps an unseen line within reach of a pointer', () => {
    layers.addLayer({ id: 'grab', type: 'line', source: 'area', paint: { 'line-opacity': 0, 'line-width': 20 } })
    expect(drawn.get('grab')!.look.lines).toMatchObject({ opacity: 0.001, width: 20 })
  })

  it('passes new data to every layer of a source', () => {
    layers.getSource('area')!.setData({ type: 'FeatureCollection', features: [] })
    expect([...drawn.values()].map(({ data }) => data.features)).toEqual([[], []])
  })

  it('leaves out shapes without a place, which the engine refuses', () => {
    const empty = { type: 'Feature', properties: {}, geometry: { type: 'LineString', coordinates: [] } }
    layers.getSource('area')!.setData(empty)
    expect(drawn.get('line')!.data.features).toEqual([])
    layers.getSource('area')!.setData({ type: 'FeatureCollection', features: [empty, area, { ...area, geometry: null }] })
    expect(drawn.get('fill')!.data.features).toHaveLength(1)
  })

  it('draws only what a simple filter lets through, and leaves another filter to the engine', () => {
    const straight = (value: boolean) => ({ ...area, properties: { straight: value } })
    layers.addSource('legs', { data: { type: 'FeatureCollection', features: [straight(true), straight(false), area] } })
    layers.addLayer({ id: 'is', type: 'line', source: 'legs', filter: ['==', ['get', 'straight'], true] })
    layers.addLayer({ id: 'not', type: 'line', source: 'legs', filter: ['!=', ['get', 'straight'], true] })
    layers.addLayer({ id: 'areas', type: 'fill', source: 'legs', filter: ['in', ['geometry-type'], ['literal', ['Polygon']]] })
    layers.addLayer({ id: 'lines', type: 'fill', source: 'legs', filter: ['in', ['geometry-type'], ['literal', ['LineString']]] })
    expect(drawn.get('areas')!.data.features).toHaveLength(3)
    expect(drawn.get('lines')!.data.features).toHaveLength(0)
    layers.addLayer({ id: 'other', type: 'line', source: 'legs', filter: ['has', 'straight'] })
    expect(drawn.get('is')!.data.features).toHaveLength(1)
    expect(drawn.get('not')!.data.features).toHaveLength(2)
    expect(drawn.get('other')).toMatchObject({ look: { only: ['has', 'straight'] }, data: { features: { length: 3 } } })
  })

  it('leaves out a layer whose look the engine refuses', () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    layers = new ResselLayers(() => { throw new Error('lines.width') })
    layers.addLayer({ id: 'line', type: 'line', source: 'area' })
    expect(layers.getLayer('line')).toBeUndefined()
    expect(warn).toHaveBeenCalled()
    warn.mockRestore()
  })

  it('repaints one property and keeps the rest', () => {
    layers.setPaintProperty('line', 'line-gradient', ['interpolate', ['linear'], ['line-progress'], 0, 'red', 1, 'blue'])
    expect(drawn.get('line')!.look.lines).toEqual({ color: '#00f', width: 3, cap: 'round', gradient: [[0, 'red'], [1, 'blue']] })
  })

  it('restacks, hides and removes', () => {
    layers.moveLayer('line', 'fill')
    expect([drawn.get('line')!.look.order, drawn.get('fill')!.look.order]).toEqual([0, 1])
    layers.setLayoutProperty('line', 'visibility', 'none')
    expect(drawn.get('line')!.visible).toBe(false)
    layers.removeLayer('line')
    expect(layers.getLayer('line')).toBeUndefined()
    expect([...drawn.keys()]).toEqual(['fill'])
  })

  it('puts a new layer on top after one below was removed', () => {
    layers.removeLayer('fill')
    layers.addLayer({ id: 'point', type: 'circle', source: 'area' })
    expect(drawn.get('point')!.look.order).toBeGreaterThan(drawn.get('line')!.look.order)
  })

  it('leaves out a layer it cannot draw', () => {
    layers.addLayer({ id: 'heat', type: 'heatmap', source: 'area' })
    expect(layers.getLayer('heat')).toBeUndefined()
    expect(drawn.has('heat')).toBe(false)
  })

  it('draws a glyph over its dot at the zooms of its layer', () => {
    const size = ['interpolate', ['linear'], ['zoom'], 13, 0.2, 15, 0.6]
    layers.addLayer({
      id: 'glyph', type: 'symbol', source: 'area', minzoom: 13.5,
      layout: { 'icon-image': ['get', 'image'], 'icon-size': size, 'icon-allow-overlap': true },
      paint: { 'icon-opacity': 0.5 },
    })
    expect(drawn.get('glyph')!.look).toEqual({
      slot: 'label', order: 2, zooms: [13.5, 24], points: { icon: ['get', 'image'], size, opacity: 0.5, whenCrowded: 'show' },
    })
  })

  it('draws a name on its side of the point, clear of its icon', () => {
    const layout = {
      'text-field': ['get', 'name'], 'text-size': 13, 'text-anchor': 'top', 'text-offset': [0, 1], 'text-max-width': 7, 'symbol-sort-key': ['get', 'sortKey'],
    }
    const paint = { 'text-color': '#123456', 'text-halo-color': '#fff', 'text-halo-width': 1.5 }
    layers.addLayer({ id: 'name', type: 'symbol', source: 'area', layout, paint })
    layers.addLayer({ id: 'marked', type: 'symbol', source: 'area', layout: { ...layout, 'icon-image': ['get', 'image'] }, paint })
    expect(drawn.get('name')!.look).toMatchObject({
      points: { label: ['get', 'name'], rank: ['get', 'sortKey'], whenCrowded: 'hide' },
      text: { size: 13, color: '#123456', halo: '#fff', haloWidth: 1.5, maxWidth: 7, side: 'below', gap: 13 },
    })
    expect(drawn.get('marked')!.look.text!.gap).toBeLessThan(13)
  })

  it('sets one picture along a line', () => {
    layers.addLayer({ id: 'arrows', type: 'symbol', source: 'area', layout: { 'symbol-placement': 'line', 'symbol-spacing': 85, 'icon-image': 'chevron' } })
    expect(drawn.get('arrows')!.look.points).toMatchObject({ icon: ['literal', 'chevron'], every: 85 })
  })
})
