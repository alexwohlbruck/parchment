import { describe, expect, test } from 'vitest'
import { FERRY_LINE, STEADY_OFFSET, TRANSITION_OFFSET } from './expressions'
import { ISOLATION_WIDTH, OCCLUDED_OPACITY } from './isolation'
import { emissive, feedRibbonLayers, ribbonVariant, routeLineLayer, routeLineSource } from './ribbon-layers'

const style = { w: 2, o: 0.9 }

describe('feedRibbonLayers', () => {
  const layers = feedRibbonLayers('nyc', style, true, FERRY_LINE)

  test('mounts the steady runs, then the ramps over them, then ferries', () => {
    expect(layers.map(l => l.spec.id)).toEqual([
      'portolan-ribbon-steady-nyc',
      'portolan-ribbon-transition-nyc',
      'portolan-ribbon-bridge-nyc',
      'portolan-ribbon-ferry-nyc',
    ])
    expect(layers.map(l => l.ramp)).toEqual([false, true, true, false])
  })

  test('reads every layer from the feed\'s own ribbons', () => {
    for (const { spec } of layers) {
      expect(spec).toMatchObject({ type: 'line', source: 'portolan-tiles-nyc', 'source-layer': 'ribbons' })
    }
  })

  test('eases a transition along its length where the engine can', () => {
    expect(layers[1].spec.paint['line-offset']).toBe(TRANSITION_OFFSET)
    expect(layers[2].spec.paint['line-offset']).toBe(STEADY_OFFSET)
  })

  test('rides a transition at the midpoint of its two slots where it cannot', () => {
    const fixed = feedRibbonLayers('nyc', style, false, FERRY_LINE)
    expect(fixed[1].spec.paint['line-offset']).toEqual(['/', ['+', ['get', 'off_from_px'], ['get', 'off_to_px']], 2])
  })

  test('draws ferries in the basemap\'s lane paint, at its opacity', () => {
    const ferry = layers[3]
    expect(ferry.spec.paint).toEqual({ 'line-color': FERRY_LINE.color, 'line-width': FERRY_LINE.width, 'line-dasharray': FERRY_LINE.dasharray })
    expect(ferry.opacity).toBe(FERRY_LINE.opacity)
    expect(layers[0].opacity).toBe(0.9)
  })
})

describe('ribbonVariant', () => {
  const spec = { id: 'r', type: 'line', paint: { 'line-color': '#f00', 'line-width': 2 } }

  test('MapLibre draws it solid at the given opacity', () => {
    expect(ribbonVariant(spec, 0.9, 'solid')).toEqual({ ...spec, paint: { ...spec.paint, 'line-opacity': 0.9 } })
  })

  test('and again as a ghost under its own id', () => {
    expect(ribbonVariant(spec, 0.25, 'ghost')).toMatchObject({ id: 'r-ghost', paint: { 'line-opacity': 0.25 } })
  })

  test('Mapbox gets one layer in the middle slot with a constant opacity and an occlusion fade', () => {
    const layer = ribbonVariant(spec, 0.9, 'mapbox')
    expect(layer.slot).toBe('middle')
    expect(layer.paint).toMatchObject({ 'line-opacity': 1, 'line-occlusion-opacity': OCCLUDED_OPACITY, 'line-emissive-strength': 1 })
    expect(layer.paint['line-color']).not.toBe('#f00')
  })
})

describe('route lines drawn outside the tiles', () => {
  test('the source carries each line\'s colour and keeps every vertex', () => {
    const source = routeLineSource([{ coordinates: [[-74, 40.7], [-73.99, 40.7]], color: '#FF6600' }])
    expect(source).toMatchObject({ type: 'geojson', tolerance: 0 })
    const [feature] = source.data.features
    expect(feature.properties.color).toBe('#FF6600')
    expect(feature.geometry.coordinates.length).toBeGreaterThanOrEqual(2)
  })

  test('the line draws at the isolated width, and its ghost fainter', () => {
    const solid = routeLineLayer('line', 'src', 1.5, 0.8, 'solid')
    const ghost = routeLineLayer('line-ghost', 'src', 1.5, 0.8, 'ghost')
    expect(solid.paint['line-width'][4]).toEqual(['*', 1.0, 1.5 * ISOLATION_WIDTH])
    expect(solid.paint['line-opacity']).toBe(0.8)
    expect(ghost.paint['line-opacity']).toBeCloseTo(0.8 * OCCLUDED_OPACITY)
  })
})

describe('emissive', () => {
  test('only Mapbox layers glow', () => {
    expect(emissive('text', true)).toEqual({ 'text-emissive-strength': 1 })
    expect(emissive('text', false)).toEqual({})
  })
})
