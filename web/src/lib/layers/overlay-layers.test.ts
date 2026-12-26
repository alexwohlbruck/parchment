import { describe, expect, test } from 'vitest'
import { adjustLightness } from '@/lib/color/color-convert'
import { LayerType, MapEngine, type Layer } from '@/types/map.types'
import { isOverlayLayer, overlayConfigurations } from './overlay-layers'

const template = (templateId: string, fields: Record<string, unknown>) =>
  ({ templateId, id: templateId, type: LayerType.CUSTOM, engine: [], ...fields }) as unknown as Layer & { templateId: string }

describe('isOverlayLayer', () => {
  test('keeps layers for this engine or for any engine', () => {
    expect(isOverlayLayer({ type: LayerType.CUSTOM, engine: [] }, MapEngine.MAPLIBRE)).toBe(true)
    expect(isOverlayLayer({ type: LayerType.CUSTOM, engine: [MapEngine.MAPLIBRE] }, MapEngine.MAPLIBRE)).toBe(true)
    expect(isOverlayLayer({ type: LayerType.CUSTOM, engine: [MapEngine.MAPBOX] }, MapEngine.MAPLIBRE)).toBe(false)
  })

  test('draws on Ressel what is made for MapLibre', () => {
    expect(isOverlayLayer({ type: LayerType.CUSTOM, engine: [MapEngine.MAPLIBRE] }, MapEngine.RESSEL)).toBe(true)
    expect(isOverlayLayer({ type: LayerType.CUSTOM, engine: [MapEngine.MAPBOX] }, MapEngine.RESSEL)).toBe(false)
    expect(isOverlayLayer({ type: LayerType.NOTES, engine: [MapEngine.MAPLIBRE] }, MapEngine.RESSEL)).toBe(false)
  })

  test('leaves out layers drawn by their own services', () => {
    expect(isOverlayLayer({ type: LayerType.FRIENDS, engine: [] }, MapEngine.MAPLIBRE)).toBe(false)
    expect(isOverlayLayer({ type: LayerType.IMAGERY, engine: [MapEngine.MAPLIBRE] }, MapEngine.MAPLIBRE)).toBe(false)
  })
})

describe('overlayConfigurations', () => {
  const primary = { light: '#896734', dark: '#c69853' }
  const overlays = overlayConfigurations(
    [
      template('default:labels', {
        configuration: {
          id: 'labels',
          type: 'symbol',
          source: { id: 'routes', type: 'vector', tiles: ['{PROXY_URL}/barrelman/routes/{z}/{x}/{y}'] },
          paint: { 'text-color': ['interpolate', ['linear'], ['measure-light', 'brightness'], 0.25, '#fff', 0.3, '#000'], 'text-emissive-strength': 1 },
          layout: { 'text-font': ['DIN Pro Medium', 'Arial Unicode MS Regular'] },
        },
      }),
      template('default:coverage', { type: LayerType.STREET_VIEW, configuration: { id: 'coverage', type: 'line', paint: {} } }),
      template('default:traffic', { engine: [MapEngine.MAPBOX], configuration: { id: 'traffic', type: 'line' } }),
    ],
    primary,
  )

  test('keys MapLibre overlays by template id, in both flavors', () => {
    expect(Object.keys(overlays)).toEqual(['default:labels', 'default:coverage'])
  })

  test('converts each flavor, keeping placeholders', () => {
    const { light, dark } = overlays['default:labels']
    expect(light.paint['text-color']).toBe('#000')
    expect(dark.paint['text-color']).toBe('#fff')
    expect(light.paint['text-emissive-strength']).toBeUndefined()
    expect(light.layout['text-font']).toEqual(['Geist SemiBold'])
    expect(light.source).toMatchObject({ tiles: ['{PROXY_URL}/barrelman/routes/{z}/{x}/{y}'] })
  })

  test('paints street imagery in each flavor primary', () => {
    expect(overlays['default:coverage'].light.paint['line-color']).toBe(adjustLightness(primary.light, -18))
    expect(overlays['default:coverage'].dark.paint['line-color']).toBe(adjustLightness(primary.dark, -18))
  })
})
