import { describe, it, expect } from 'vitest'
import { annotationFeature } from './annotation-features'
import {
  annotationMarkerSpec,
  annotationMarkerSpecs,
  annotationIconSpecs,
  annotationStyle,
} from './annotation-style'
import { annotation } from '@/test/fixtures/canvas/annotation-fixtures'

describe('annotationStyle', () => {
  it('draws a mark that was never styled exactly as it always was', () => {
    const style = annotationStyle(annotation({ tool: 'polygon' }))
    expect(style).toMatchObject({
      strokeWidth: 3,
      strokeOpacity: 1,
      strokeStyle: 'solid',
      fillOpacity: 0.18,
    })
  })

  it('rounds the ends of a stroke unless told otherwise', () => {
    expect(annotationStyle(annotation({ tool: 'line' })).strokeCap).toBe(
      'round',
    )
    expect(
      annotationStyle(annotation({ tool: 'line', strokeCap: 'square' }))
        .strokeCap,
    ).toBe('square')
  })

  it('carries the cap to the feature, where the line layer reads it', () => {
    // Data-driven in both engines, so it rides on the feature rather than
    // splitting the stroke into another layer.
    const feature = annotationFeature(
      annotation({
        tool: 'line',
        positions: [
          [0, 0],
          [1, 1],
        ],
        strokeCap: 'butt',
      }),
    )
    expect(feature?.properties?.strokeCap).toBe('butt')
  })

  it('gives a doodle the thickness it was drawn at', () => {
    expect(annotationStyle(annotation({ tool: 'doodle' })).strokeWidth).toBe(4)
    expect(
      annotationStyle(annotation({ tool: 'doodle', strokeWidth: 12 }))
        .strokeWidth,
    ).toBe(12)
  })

  it("fills with the mark's own colour until told otherwise", () => {
    expect(
      annotationStyle(annotation({ tool: 'polygon', color: 'teal' })).fillColor,
    ).toBe('teal')
    expect(
      annotationStyle(
        annotation({ tool: 'polygon', color: 'teal', fillColor: 'sky' }),
      ).fillColor,
    ).toBe('sky')
  })

  it('resolves both colours through the same resolver', () => {
    const style = annotationStyle(
      annotation({ tool: 'polygon', fillColor: 'teal' }),
      color => (color === 'teal' ? '#0d9488' : color),
    )
    expect(style.fillColor).toBe('#0d9488')
  })

  it('puts every style property on the feature for the paint to read', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'polygon',
        positions: [
          [0, 0],
          [0, 1],
          [1, 1],
        ],
        strokeStyle: 'dashed',
        fillOpacity: 0.5,
      }),
    )
    expect(feature?.properties).toMatchObject({
      strokeStyle: 'dashed',
      fillOpacity: 0.5,
      strokeWidth: 3,
    })
  })
})

/**
 * A pin's shape decides which of two mechanisms draws it: a disc gets a circle
 * plate with a bare glyph over it, anything else gets a single baked image. So
 * exactly one of the two registration lists has to claim any given pin — a pin
 * in both draws twice, a pin in neither draws nothing.
 */
describe('marker shapes', () => {
  const resolve = (c: string) => c

  it('defaults a pin to a disc, which needs no baked image', () => {
    expect(
      annotationMarkerSpec(annotation({ tool: 'pin' }), resolve, false),
    ).toBeNull()
  })

  it('bakes a marker for the shapes that carry their own plate', () => {
    for (const markerShape of ['square', 'glyph'] as const) {
      const spec = annotationMarkerSpec(
        annotation({ tool: 'pin', markerShape, icon: 'Train' }),
        resolve,
        false,
      )
      expect(spec).toMatchObject({
        shape: markerShape,
        name: 'Train',
        pack: 'lucide',
      })
    }
  })

  it('never bakes one for something that is not a pin', () => {
    expect(
      annotationMarkerSpec(
        annotation({ tool: 'polygon', markerShape: 'square' }),
        resolve,
        false,
      ),
    ).toBeNull()
  })

  it('claims each pin exactly once across the two registration lists', () => {
    const marks = [
      annotation({ id: 'a', tool: 'pin' }),
      annotation({ id: 'b', tool: 'pin', markerShape: 'square' }),
      annotation({ id: 'c', tool: 'pin', markerShape: 'glyph' }),
    ]
    expect(annotationIconSpecs(marks)).toHaveLength(1)
    expect(annotationMarkerSpecs(marks, resolve, false)).toHaveLength(2)
  })

  it('puts the baked image on the feature, and nothing on a disc', () => {
    const disc = annotationFeature(annotation({ tool: 'pin' }), resolve, false)
    const square = annotationFeature(
      annotation({ tool: 'pin', markerShape: 'square' }),
      resolve,
      false,
    )
    expect(disc?.properties?.markerImage).toBe('')
    expect(square?.properties?.markerImage).toContain('pm|square')
    expect(disc?.properties?.markerShape).toBe('disc')
  })

  it('gives the same pin different images by flavor, so it turns with the map', () => {
    const mark = annotation({ tool: 'pin', markerShape: 'square' })
    const day = annotationFeature(mark, resolve, false)?.properties?.markerImage
    const night = annotationFeature(mark, resolve, true)?.properties
      ?.markerImage
    expect(day).not.toBe(night)
  })
})
