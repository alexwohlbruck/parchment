import { describe, expect, it, vi } from 'vitest'
import { adjustLightness } from '@/lib/color/color-convert'
import { LayerType, type Layer } from '@/types/map.types'
import { streetViewPaint, themedStreetViewLayer } from './street-view-paint'

const PRIMARY = '#3366cc'

describe('streetViewPaint', () => {
  it('fills circles brighter and outlines them darker than the primary', () => {
    const paint = streetViewPaint({ type: 'circle' }, PRIMARY)
    expect(paint['circle-color']).toBe(adjustLightness(PRIMARY, 8))
    expect(paint['circle-stroke-color']).toBe(adjustLightness(PRIMARY, -18))
    expect(paint['circle-opacity']).toBe(0.85)
  })

  it('keeps the opacities a layer already set', () => {
    const paint = streetViewPaint({ type: 'line', paint: { 'line-opacity': 0.3 } }, PRIMARY)
    expect(paint['line-color']).toBe(adjustLightness(PRIMARY, -18))
    expect(paint['line-opacity']).toBe(0.3)
  })
})

describe('themedStreetViewLayer', () => {
  it('leaves other layers alone without reading the theme', () => {
    const primary = vi.fn(() => PRIMARY)
    const layer = { type: LayerType.CUSTOM, configuration: { type: 'line' } } as unknown as Layer
    expect(themedStreetViewLayer(layer, primary)).toBe(layer)
    expect(primary).not.toHaveBeenCalled()
  })

  it('paints a copy of a street-view layer', () => {
    const layer = { type: LayerType.STREET_VIEW, configuration: { type: 'line' } } as unknown as Layer
    const themed = themedStreetViewLayer(layer, () => PRIMARY)
    expect(themed).not.toBe(layer)
    expect((themed.configuration as any).paint['line-color']).toBe(adjustLightness(PRIMARY, -18))
    expect((layer.configuration as any).paint).toBeUndefined()
  })
})
