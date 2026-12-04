import { describe, it, expect } from 'vitest'
import * as turf from '@turf/turf'
import type { Feature, Polygon, Position } from 'geojson'
import {
  annotationBounds,
  annotationFeature,
  annotationsCollection,
  guideFeature,
} from './annotation-features'
import {
  createAnnotation,
  TOOL_AUTOCOMPLETES,
  TOOL_MINIMUM,
} from './annotation-tools'
import { annotation } from '@/test/fixtures/canvas/annotation-fixtures'

describe('annotationFeature', () => {
  it('draws a pin as a point', () => {
    const feature = annotationFeature(
      annotation({ tool: 'pin', positions: [[1, 2]] }),
    )

    expect(feature?.geometry).toEqual({ type: 'Point', coordinates: [1, 2] })
  })

  it('draws a line through every click', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'line',
        positions: [
          [0, 0],
          [1, 1],
          [2, 0],
        ],
      }),
    )

    expect(feature?.geometry.type).toBe('LineString')
    expect(
      (feature?.geometry as never as { coordinates: number[][] }).coordinates,
    ).toHaveLength(3)
  })

  it('closes a polygon so the user never has to click the first vertex twice', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'polygon',
        positions: [
          [0, 0],
          [2, 0],
          [2, 2],
        ],
      }),
    )
    const ring = (feature?.geometry as never as { coordinates: number[][][] })
      .coordinates[0]

    expect(ring).toHaveLength(4)
    expect(ring[0]).toEqual(ring[ring.length - 1])
  })

  it('turns two opposite corners into a rectangle', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'rectangle',
        positions: [
          [0, 0],
          [2, 3],
        ],
      }),
    )
    const ring = (feature?.geometry as never as { coordinates: number[][][] })
      .coordinates[0]

    expect(ring).toEqual([
      [0, 0],
      [2, 0],
      [2, 3],
      [0, 3],
      [0, 0],
    ])
  })

  it('keeps a circle as a centre and a radius, not a frozen ring', () => {
    const drawn = createAnnotation('circle', [
      [0, 0],
      [0.01, 0],
    ])

    expect(drawn.positions).toHaveLength(1)
    expect(drawn.radiusMeters).toBeGreaterThan(0)
    // One position is enough once the radius is known.
    expect(annotationFeature(drawn)?.geometry.type).toBe('Polygon')
  })

  it('draws nothing until a tool has the clicks it needs', () => {
    expect(
      annotationFeature(annotation({ tool: 'line', positions: [[0, 0]] })),
    ).toBeNull()
    expect(
      annotationFeature(
        annotation({
          tool: 'polygon',
          positions: [
            [0, 0],
            [1, 1],
          ],
        }),
      ),
    ).toBeNull()
  })

  it('carries colour and label onto the feature for the paint expressions', () => {
    const feature = annotationFeature(
      annotation({ tool: 'pin', color: '#123456', label: 'Camp' }),
    )

    expect(feature?.properties).toMatchObject({
      color: '#123456',
      label: 'Camp',
    })
  })
})

describe('the label toggle', () => {
  it('draws a label when there is one', () => {
    const feature = annotationFeature(
      annotation({ tool: 'pin', label: 'Camp' }),
    )

    expect(feature?.properties?.label).toBe('Camp')
  })

  it('withholds it when the toggle is off, keeping the name for the list', () => {
    const withheld = annotation({
      tool: 'pin',
      label: 'Camp',
      labelVisible: false,
    })

    // The style layer draws nothing, but the annotation still knows its name.
    expect(annotationFeature(withheld)?.properties?.label).toBe('')
    expect(withheld.label).toBe('Camp')
  })

  it('treats an unset toggle as visible, so old marks keep their labels', () => {
    expect(
      annotationFeature(annotation({ tool: 'pin', label: 'Camp' }))?.properties
        ?.label,
    ).toBe('Camp')
  })
})

describe('annotationsCollection', () => {
  it('skips hidden annotations and incomplete ones', () => {
    const collection = annotationsCollection([
      annotation({ id: 'a', tool: 'pin' }),
      annotation({ id: 'b', tool: 'pin', visible: false }),
      annotation({ id: 'c', tool: 'polygon', positions: [[0, 0]] }),
    ])

    expect(collection.features).toHaveLength(1)
  })

  it('copes with a canvas that has no annotations at all', () => {
    expect(annotationsCollection(undefined).features).toEqual([])
  })
})

describe('the route tool', () => {
  it('draws the snapped path when the engine has returned one', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'route',
        positions: [
          [0, 0],
          [1, 1],
        ],
        routed: {
          geometry: [
            [0, 0],
            [0.4, 0.7],
            [1, 1],
          ],
          mode: 'walking',
        },
      }),
    )

    expect(
      (feature?.geometry as never as { coordinates: number[][] }).coordinates,
    ).toHaveLength(3)
    expect(feature?.properties?.routed).toBe(true)
  })

  it('falls back to the straight line while the engine is still thinking', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'route',
        positions: [
          [0, 0],
          [1, 1],
        ],
      }),
    )

    // The shape must never blink out mid-draw.
    expect(
      (feature?.geometry as never as { coordinates: number[][] }).coordinates,
    ).toEqual([
      [0, 0],
      [1, 1],
    ])
    expect(feature?.properties?.routed).toBe(false)
  })

  it('keeps the waypoints alongside the path, so it can be re-snapped', () => {
    const created = createAnnotation(
      'route',
      [
        [0, 0],
        [1, 1],
      ],
      { color: '#000000' },
      {
        geometry: [
          [0, 0],
          [0.5, 0.5],
          [1, 1],
        ],
        mode: 'cycling',
      },
    )

    expect(created.positions).toEqual([
      [0, 0],
      [1, 1],
    ])
    expect(created.routed?.mode).toBe('cycling')
  })

  it('waits for a second waypoint, like a line', () => {
    expect(TOOL_MINIMUM.route).toBe(2)
    expect(TOOL_AUTOCOMPLETES.route).toBe(false)
  })
})

describe('guideFeature', () => {
  const cursor = [5, 5]

  it('rubber-bands from the last vertex to the cursor', () => {
    const guide = guideFeature(
      'line',
      [
        [0, 0],
        [1, 1],
      ],
      cursor,
    )

    expect(
      (guide?.geometry as never as { coordinates: number[][] }).coordinates,
    ).toEqual([[1, 1], cursor])
    expect(guide?.properties?.guide).toBe(true)
  })

  it('shows both open edges of a polygon, so the ring reads as a ring', () => {
    const guide = guideFeature(
      'polygon',
      [
        [0, 0],
        [1, 0],
        [1, 1],
      ],
      cursor,
    )

    expect(
      (guide?.geometry as never as { coordinates: number[][] }).coordinates,
    ).toEqual([[1, 1], cursor, [0, 0]])
  })

  it('offers nothing for tools that preview as their real shape', () => {
    expect(guideFeature('circle', [[0, 0]], cursor)).toBeNull()
    expect(guideFeature('pin', [[0, 0]], cursor)).toBeNull()
    // A rectangle's depth previews as the shape itself, once it has a baseline.
    expect(
      guideFeature(
        'rectangle',
        [
          [0, 0],
          [1, 0],
        ],
        cursor,
      ),
    ).toBeNull()
  })

  it('offers nothing before the first click, or once the pointer leaves', () => {
    expect(guideFeature('line', [], cursor)).toBeNull()
    expect(guideFeature('line', [[0, 0]], null)).toBeNull()
  })
})

describe('annotationsCollection selection', () => {
  it('marks the selected mark on its feature rather than in a layer filter', () => {
    const collection = annotationsCollection(
      [
        annotation({ id: 'a', tool: 'pin' }),
        annotation({ id: 'b', tool: 'pin' }),
      ],
      'b',
    )

    // A filter lives in the layer configuration, so selecting a mark by
    // filter means taking the layer off the map and putting it back.
    expect(collection.features[0].properties?.selected).toBeUndefined()
    expect(collection.features[1].properties?.selected).toBe(true)
  })

  it('marks nothing when there is no selection', () => {
    const collection = annotationsCollection([annotation({ tool: 'pin' })])
    expect(collection.features[0].properties?.selected).toBeUndefined()
  })
})

describe('angled rectangles', () => {
  const ring = (positions: Position[]) =>
    (
      annotationFeature(
        annotation({ tool: 'rectangle', positions }),
      ) as Feature<Polygon>
    ).geometry.coordinates[0]

  it('opens a rectangle at whatever angle its baseline runs', () => {
    // A baseline heading north-east, then a depth off to one side.
    const corners = ring([
      [0, 0],
      [0.01, 0.01],
      [0.02, 0],
    ])

    expect(corners).toHaveLength(5)
    expect(corners[0]).toEqual(corners[4])
    // Nothing is axis-aligned, so no two corners share a coordinate.
    expect(corners[1][0]).not.toBeCloseTo(corners[2][0], 6)
    expect(corners[1][1]).not.toBeCloseTo(corners[2][1], 6)
  })

  it('keeps the corners square', () => {
    const corners = ring([
      [0, 0],
      [0.01, 0.006],
      [0.014, -0.004],
    ])
    const merc = (position: Position) =>
      turf.toMercator(position as [number, number])

    // Adjacent edges of a rectangle meet at a right angle: their dot product
    // is zero however the shape is turned.
    for (let i = 0; i < 3; i++) {
      const [a, b, c] = [corners[i], corners[i + 1], corners[(i + 2) % 4]].map(
        merc,
      )
      const first = [b[0] - a[0], b[1] - a[1]]
      const second = [c[0] - b[0], c[1] - b[1]]
      const dot = first[0] * second[0] + first[1] * second[1]
      const scale = Math.hypot(...first) * Math.hypot(...second)
      expect(Math.abs(dot / scale)).toBeLessThan(1e-6)
    }
  })

  it('still reads two opposite corners as an upright rectangle', () => {
    // Rectangles made before they could be angled hold only two positions.
    expect(
      ring([
        [0, 0],
        [2, 3],
      ]),
    ).toEqual([
      [0, 0],
      [2, 0],
      [2, 3],
      [0, 3],
      [0, 0],
    ])
  })
})

describe('label and colour on the feature', () => {
  it('resolves a colour name into something the map can paint', () => {
    const feature = annotationFeature(
      annotation({ tool: 'pin', color: 'teal' }),
      color => (color === 'teal' ? '#0d9488' : color),
    )
    expect(feature?.properties?.color).toBe('#0d9488')
  })

  it('leaves a custom colour exactly as it was given', () => {
    const feature = annotationFeature(
      annotation({ tool: 'pin', color: '#123456' }),
      color => color,
    )
    expect(feature?.properties?.color).toBe('#123456')
  })

  it('carries the label position, defaulting to below the mark', () => {
    expect(
      annotationFeature(annotation({ tool: 'pin' }))?.properties?.labelPosition,
    ).toBe('bottom')
    expect(
      annotationFeature(annotation({ tool: 'pin', labelPosition: 'left' }))
        ?.properties?.labelPosition,
    ).toBe('left')
  })
})

describe('doodles', () => {
  it('draws as the line it was drawn as', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'doodle',
        positions: [
          [0, 0],
          [1, 1],
          [2, 0],
        ],
      }),
    )
    expect(feature?.geometry.type).toBe('LineString')
  })

  it('carries its own thickness, so one layer can draw every stroke', () => {
    const feature = annotationFeature(
      annotation({
        tool: 'doodle',
        positions: [
          [0, 0],
          [1, 1],
        ],
        strokeWidth: 14,
      }),
    )
    expect(feature?.properties?.strokeWidth).toBe(14)
  })
})

describe('annotationBounds', () => {
  it('is a point for a pin and a box for a line', () => {
    expect(annotationBounds(annotation({ positions: [[3, 4]] }))).toEqual([3, 4, 3, 4])
    expect(
      annotationBounds(
        annotation({
          tool: 'line',
          positions: [
            [0, 1],
            [2, -1],
          ],
        }),
      ),
    ).toEqual([0, -1, 2, 1])
  })

  it('is null for a mark with nothing to draw yet', () => {
    expect(annotationBounds(annotation({ tool: 'line', positions: [[0, 0]] }))).toBeNull()
  })
})
