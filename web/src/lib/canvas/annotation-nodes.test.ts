import { describe, it, expect } from 'vitest'
import * as turf from '@turf/turf'
import {
  annotationMidpoints,
  annotationNodes,
  insertNode,
  moveNode,
  removeNode,
} from './annotation-nodes'
import { annotation } from '@/test/fixtures/canvas/annotation-fixtures'

describe('reshaping a mark', () => {
  it('hands back a handle for every position', () => {
    const nodes = annotationNodes(
      annotation({
        tool: 'line',
        positions: [
          [0, 0],
          [1, 1],
          [2, 0],
        ],
      }),
    )
    expect(nodes.map(node => node.index)).toEqual([0, 1, 2])
    expect(nodes.every(node => node.kind === 'vertex')).toBe(true)
  })

  it('gives a circle a radius handle, since its edge was never a click', () => {
    const nodes = annotationNodes(
      annotation({ tool: 'circle', positions: [[0, 0]], radiusMeters: 500 }),
    )
    expect(nodes.map(node => node.kind)).toEqual(['vertex', 'radius'])
    expect(
      turf.distance([0, 0], nodes[1].position, { units: 'meters' }),
    ).toBeCloseTo(500, 0)
  })

  it('resizes a circle rather than moving its centre', () => {
    const circle = annotation({
      tool: 'circle',
      positions: [[0, 0]],
      radiusMeters: 500,
    })
    const to = turf.destination(turf.point([0, 0]), 900, 90, {
      units: 'meters',
    }).geometry.coordinates

    const patch = moveNode(circle, { index: -1, kind: 'radius' }, to)
    expect(patch.radiusMeters).toBeCloseTo(900, 0)
    expect(patch.positions).toBeUndefined()
  })

  it('moves the position a vertex stands for', () => {
    const line = annotation({
      tool: 'line',
      positions: [
        [0, 0],
        [1, 1],
      ],
    })
    expect(
      moveNode(line, { index: 1, kind: 'vertex' }, [5, 5]).positions,
    ).toEqual([
      [0, 0],
      [5, 5],
    ])
  })

  it('offers a midpoint per edge, wrapping a polygon closed', () => {
    const line = annotation({
      tool: 'line',
      positions: [
        [0, 0],
        [2, 0],
        [4, 0],
      ],
    })
    const polygon = annotation({
      tool: 'polygon',
      positions: [
        [0, 0],
        [2, 0],
        [2, 2],
      ],
    })

    // A line has one fewer edge than it has points; a closed ring has one each.
    expect(annotationMidpoints(line)).toHaveLength(2)
    expect(annotationMidpoints(polygon)).toHaveLength(3)
    expect(annotationMidpoints(annotation({ tool: 'rectangle' }))).toEqual([])
  })

  it('adds a vertex where a midpoint was dragged from', () => {
    const line = annotation({
      tool: 'line',
      positions: [
        [0, 0],
        [4, 0],
      ],
    })
    expect(insertNode(line, 1, [2, 0]).positions).toEqual([
      [0, 0],
      [2, 0],
      [4, 0],
    ])
  })

  it('refuses to take a vertex a shape cannot spare', () => {
    const triangle = annotation({
      tool: 'polygon',
      positions: [
        [0, 0],
        [2, 0],
        [2, 2],
      ],
    })
    expect(removeNode(triangle, 1)).toBeNull()

    const quad = annotation({
      tool: 'polygon',
      positions: [
        [0, 0],
        [2, 0],
        [2, 2],
        [0, 2],
      ],
    })
    expect(removeNode(quad, 1)?.positions).toHaveLength(3)
  })
})
