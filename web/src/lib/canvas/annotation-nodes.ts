import * as turf from '@turf/turf'
import type { Position } from 'geojson'
import { type CanvasAnnotation } from '@/types/canvas.types'
import { TOOL_MINIMUM } from '@/lib/canvas/annotation-tools'

/**
 * The handles a committed mark can be reshaped by.
 *
 * These are the positions that were clicked, not the geometry they imply — so
 * a rectangle stays a rectangle when a corner moves, and a circle stays round.
 * A circle's radius has no clicked position left once it is committed, so it
 * gets a handle due east of the centre.
 */
export interface AnnotationNode {
  /** Index into `positions`, or -1 for a circle's radius handle. */
  index: number
  position: Position
  kind: 'vertex' | 'radius'
}

export function annotationNodes(
  annotation: CanvasAnnotation,
): AnnotationNode[] {
  const { tool, positions } = annotation

  if (tool === 'circle' && annotation.radiusMeters) {
    const centre = positions[0]
    if (!centre) return []
    return [
      { index: 0, position: centre, kind: 'vertex' },
      {
        index: -1,
        position: turf.destination(
          turf.point(centre),
          annotation.radiusMeters,
          90,
          { units: 'meters' },
        ).geometry.coordinates,
        kind: 'radius',
      },
    ]
  }

  return positions.map((position, index) => ({
    index,
    position,
    kind: 'vertex' as const,
  }))
}

/**
 * Where a new vertex could be added: the middle of each edge.
 *
 * Only for the shapes made of a run of points. A rectangle's corners are
 * fixed by its three defining clicks, and a circle has no edges to split.
 */
export function annotationMidpoints(
  annotation: CanvasAnnotation,
): { index: number; position: Position }[] {
  const { tool, positions } = annotation
  if (tool !== 'line' && tool !== 'route' && tool !== 'polygon') return []
  if (positions.length < 2) return []

  // A polygon's closing edge can be split too, so its last midpoint wraps.
  const edges = tool === 'polygon' ? positions.length : positions.length - 1
  return Array.from({ length: edges }, (_unused, index) => {
    const from = positions[index]
    const to = positions[(index + 1) % positions.length]
    return {
      index: index + 1,
      position: turf.midpoint(turf.point(from), turf.point(to)).geometry
        .coordinates,
    }
  })
}

/**
 * A mark with one of its nodes moved.
 *
 * Returns the fields that changed rather than the whole annotation, so the
 * caller patches rather than replaces — a route keeps the path it snapped
 * until it is asked for a new one.
 */
export function moveNode(
  annotation: CanvasAnnotation,
  node: Pick<AnnotationNode, 'index' | 'kind'>,
  to: Position,
): Partial<CanvasAnnotation> {
  if (node.kind === 'radius') {
    return {
      radiusMeters: turf.distance(annotation.positions[0], to, {
        units: 'meters',
      }),
    }
  }
  return {
    positions: annotation.positions.map((position, index) =>
      index === node.index ? to : position,
    ),
  }
}

/** A mark with a vertex added partway along it. */
export function insertNode(
  annotation: CanvasAnnotation,
  index: number,
  at: Position,
): Partial<CanvasAnnotation> {
  const positions = [...annotation.positions]
  positions.splice(index, 0, at)
  return { positions }
}

/** A mark with a vertex taken out, or nothing if that would break it. */
export function removeNode(
  annotation: CanvasAnnotation,
  index: number,
): Partial<CanvasAnnotation> | null {
  if (annotation.positions.length <= TOOL_MINIMUM[annotation.tool]) return null
  return {
    positions: annotation.positions.filter((_unused, i) => i !== index),
  }
}

/**
 * A whole mark picked up at `from` and put down at `to`.
 *
 * Everything moves by the same offset, including the path a route snapped to
 * and the reach an isochrone was given, so the mark keeps its shape on the way
 * and only has to be asked for again once it lands.
 */
export function translateAnnotation(
  annotation: CanvasAnnotation,
  from: Position,
  to: Position,
): Partial<CanvasAnnotation> {
  const dLng = to[0] - from[0]
  const dLat = to[1] - from[1]
  const shift = ([lng, lat, ...rest]: Position): Position => [
    lng + dLng,
    lat + dLat,
    ...rest,
  ]
  return {
    positions: annotation.positions.map(shift),
    ...(annotation.routed && {
      routed: {
        ...annotation.routed,
        geometry: annotation.routed.geometry.map(shift),
      },
    }),
    ...(annotation.isochrone && {
      isochrone: {
        ...annotation.isochrone,
        geometry: annotation.isochrone.geometry.map(ring => ring.map(shift)),
      },
    }),
  }
}
