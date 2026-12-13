import { describe, expect, it } from 'vitest'
import { cssColorToRgba, translateLayer } from './layer-translation'

describe('cssColorToRgba', () => {
  it('reads hex in every length', () => {
    expect(cssColorToRgba('#fff')).toEqual([1, 1, 1, 1])
    expect(cssColorToRgba('#ff000080')?.[3]).toBeCloseTo(128 / 255, 6)
  })

  it('reads rgb and rgba with commas or spaces', () => {
    expect(cssColorToRgba('rgb(255, 0, 0)')).toEqual([1, 0, 0, 1])
    expect(cssColorToRgba('rgba(0 0 255 / 50%)')).toEqual([0, 0, 1, 0.5])
  })
})

describe('translateLayer', () => {
  it('draws a line layer as lines only, its opacity in the alpha', () => {
    const layer = translateLayer({ type: 'line', paint: { 'line-color': '#ff0000', 'line-width': 8, 'line-opacity': 0.5 } })!
    expect(layer.polylineStyle).toEqual({ color: [1, 0, 0, 0.5], widthPoints: 8 })
    expect(layer.polygonStyle.fillColor[3]).toBe(0)
    expect(layer.pointStyle.color[3]).toBe(0)
  })

  it('falls back where a paint value is an expression', () => {
    const layer = translateLayer({ type: 'line', paint: { 'line-color': ['get', 'color'], 'line-width': ['interpolate', ['linear'], ['zoom'], 10, 1, 16, 6] } })!
    expect(layer.polylineStyle.widthPoints).toBe(2)
    expect(layer.polylineStyle.color[3]).toBe(1)
  })

  it('outlines a fill only when the layer asks for it', () => {
    expect(translateLayer({ type: 'fill', paint: { 'fill-color': '#000' } })!.polygonStyle.strokeWidthPoints).toBe(0)
    expect(translateLayer({ type: 'fill', paint: { 'fill-color': '#000', 'fill-outline-color': '#fff' } })!.polygonStyle.strokeWidthPoints).toBe(1)
  })

  it('keeps a layer to its zoom range', () => {
    expect(translateLayer({ type: 'circle', minzoom: 12 })!.zoomRange).toEqual([12, 24])
  })

  it('declines layer types the engine cannot draw', () => {
    expect(translateLayer({ type: 'symbol' })).toBeNull()
  })
})
