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

  it('draws only what a simple filter lets through, and no layer with another filter', () => {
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
    expect(drawn.has('other')).toBe(false)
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
    layers.addLayer({ id: 'names', type: 'symbol', source: 'area' })
    expect(layers.getLayer('names')).toBeUndefined()
    expect(drawn.has('names')).toBe(false)
  })
})
