import { describe, it, expect } from 'vitest'
import { annotationFeature } from './annotation-features'
import { annotationMeasurement, annotationMetrics } from './annotation-metrics'
import { annotation } from '@/test/fixtures/canvas/annotation-fixtures'

describe('annotationMeasurement', () => {
  it('measures a line along its path', () => {
    const measure = annotationMeasurement(
      annotation({
        tool: 'line',
        positions: [
          [0, 0],
          [0, 1],
        ],
      }),
    )
    expect(measure?.kind).toBe('length')
    // A degree of latitude is about 111 km anywhere.
    expect(measure!.value).toBeGreaterThan(110_000)
    expect(measure!.value).toBeLessThan(112_000)
  })

  it('measures a route along the path it snapped to, not its waypoints', () => {
    const straight = annotationMeasurement(
      annotation({
        tool: 'route',
        positions: [
          [0, 0],
          [0, 1],
        ],
      }),
    )!
    const snapped = annotationMeasurement(
      annotation({
        tool: 'route',
        positions: [
          [0, 0],
          [0, 1],
        ],
        routed: {
          geometry: [
            [0, 0],
            [0, 0.5],
            [0, 2],
          ],
          mode: 'walking',
        },
      }),
    )!
    expect(snapped.value).toBeGreaterThan(straight.value)
  })

  it('measures the shapes that enclose something by area', () => {
    const polygon = annotationMeasurement(
      annotation({
        tool: 'polygon',
        positions: [
          [0, 0],
          [0, 1],
          [1, 1],
        ],
      }),
    )
    const circle = annotationMeasurement(
      annotation({ tool: 'circle', positions: [[0, 0]], radiusMeters: 1000 }),
    )

    expect(polygon?.kind).toBe('area')
    expect(circle?.kind).toBe('area')
    // pi r squared, near enough.
    expect(circle!.value).toBeCloseTo(Math.PI * 1000 * 1000, -4)
  })

  it('has nothing to say about a pin', () => {
    expect(annotationMeasurement(annotation({ tool: 'pin' }))).toBeNull()
  })
})

describe('annotationMetrics', () => {
  it('gives a shape its area and its perimeter, not one or the other', () => {
    const metrics = annotationMetrics(
      annotation({
        tool: 'polygon',
        positions: [
          [0, 0],
          [0, 1],
          [1, 1],
        ],
      }),
    )
    expect(metrics.map(m => m.key)).toEqual(['area', 'perimeter'])
  })

  it('describes a circle three ways', () => {
    const metrics = annotationMetrics(
      annotation({ tool: 'circle', positions: [[0, 0]], radiusMeters: 1000 }),
    )
    expect(metrics.map(m => m.key)).toEqual(['radius', 'circumference', 'area'])
    expect(metrics[1].value).toBeCloseTo(2 * Math.PI * 1000, -1)
  })

  it('measures an isochrone by the ground it covers', () => {
    const metrics = annotationMetrics(
      annotation({
        tool: 'isochrone',
        positions: [[0, 0]],
        isochrone: {
          geometry: [
            [
              [0, 0],
              [0, 1],
              [1, 1],
              [0, 0],
            ],
          ],
          mode: 'walk',
          minutes: 15,
        },
      }),
    )
    expect(metrics.map(m => m.key)).toEqual(['area', 'perimeter'])
    expect(metrics[0].value).toBeGreaterThan(0)
  })

  it('leads with the area where a shape has one, and the length otherwise', () => {
    expect(
      annotationMeasurement(
        annotation({
          tool: 'polygon',
          positions: [
            [0, 0],
            [0, 1],
            [1, 1],
          ],
        }),
      )?.key,
    ).toBe('area')
    expect(
      annotationMeasurement(
        annotation({
          tool: 'line',
          positions: [
            [0, 0],
            [0, 1],
          ],
        }),
      )?.key,
    ).toBe('length')
  })

  it('draws an isochrone only once the engine has answered', () => {
    // A point is not a reachable area; better to draw nothing than a dot.
    expect(
      annotationFeature(annotation({ tool: 'isochrone', positions: [[0, 0]] })),
    ).toBeNull()
  })
})
