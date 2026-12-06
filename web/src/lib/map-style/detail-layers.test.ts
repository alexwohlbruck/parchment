import { describe, expect, it } from 'vitest'
import { OBJECT_FLAT_LAYERS, objectLabelAnchor } from './detail-layers'

const layer = (id: string, type = 'line') => ({ id, type })

describe('objectLabelAnchor', () => {
  it('is the first symbol layer past the last flat object layer', () => {
    const layers = [
      layer('Road glyph', 'symbol'),
      layer(OBJECT_FLAT_LAYERS[0], 'circle'),
      layer('Building 3D', 'fill-extrusion'),
      layer(OBJECT_FLAT_LAYERS[2], 'symbol'),
      layer('Roads'),
      layer('Golf hole number', 'symbol'),
      layer('Place labels', 'symbol'),
    ]
    expect(objectLabelAnchor(layers)).toBe('Golf hole number')
  })

  it('is undefined when the style has no flat object layers', () => {
    expect(objectLabelAnchor([layer('Road glyph', 'symbol')])).toBeUndefined()
  })

  it('is undefined when no symbol layer follows them', () => {
    expect(objectLabelAnchor([layer(OBJECT_FLAT_LAYERS[0], 'circle'), layer('Roads')])).toBeUndefined()
  })
})
