import * as turf from '@turf/turf'
import type { Position } from 'geojson'
import { newCanvasId } from '@/lib/canvas/canvas-body'
import {
  type AnnotationTool,
  type CanvasAnnotation,
} from '@/types/canvas.types'
import { drawStylePatch, type DrawStyle } from '@/lib/canvas/canvas-draw-style'
import { DEFAULT_ANNOTATION_COLOR } from '@/lib/canvas/annotation-style'

/** Sticky notes default to a sticky-note yellow rather than the pin colour. */
export const DEFAULT_NOTE_COLOR = 'citrine'

/** How many clicks a tool needs before it can be committed. */
export const TOOL_MINIMUM: Record<AnnotationTool, number> = {
  pin: 1,
  line: 2,
  route: 2,
  polygon: 3,
  // A baseline and then its depth, so a rectangle can sit at any angle.
  rectangle: 3,
  circle: 2,
  // One click sets the origin; the engine supplies the shape.
  isochrone: 1,
  // A stroke, not a series of clicks — two points is the shortest mark.
  doodle: 2,
  text: 1,
  note: 1,
}

/**
 * Tools that finish on their own once they have what they need. A rectangle
 * is a baseline and a depth, a circle is a centre and an edge — there is
 * nothing to add, so waiting for a Done press would only be ceremony.
 */
export const TOOL_AUTOCOMPLETES: Record<AnnotationTool, boolean> = {
  pin: true,
  line: false,
  // A route keeps taking waypoints until you say you're done, like a line.
  route: false,
  polygon: false,
  rectangle: true,
  circle: true,
  // Committed once the engine answers, not when the origin is clicked.
  isochrone: false,
  // Committed when the pointer lifts.
  doodle: false,
  text: true,
  note: true,
}

/** Marks that are words placed on the map rather than shapes drawn on it. */
export const isTextTool = (tool: AnnotationTool) =>
  tool === 'text' || tool === 'note'

/** A fresh annotation from a tool and the positions clicked for it. */
export function createAnnotation(
  tool: AnnotationTool,
  positions: Position[],
  style: DrawStyle = {},
  routed?: CanvasAnnotation['routed'],
): CanvasAnnotation {
  const annotation: CanvasAnnotation = {
    id: newCanvasId('an'),
    tool,
    positions,
    color: tool === 'note' ? DEFAULT_NOTE_COLOR : DEFAULT_ANNOTATION_COLOR,
    // Whatever the toolbar was set to, minus anything this tool can't draw.
    ...drawStylePatch(tool, style),
    ...(tool === 'route' && routed ? { routed } : {}),
  }
  // A circle's radius is fixed when it's drawn: keeping it as a distance
  // means the shape survives its centre being moved later.
  if (tool === 'circle' && positions.length >= 2) {
    annotation.radiusMeters = turf.distance(positions[0], positions[1], {
      units: 'meters',
    })
    annotation.positions = [positions[0]]
  }
  return annotation
}

/** Whether a tool has enough positions to be committed. */
export function isComplete(tool: AnnotationTool, count: number): boolean {
  return count >= TOOL_MINIMUM[tool]
}

/** What Add point does at the crosshair, named on the button. */
export type CrosshairAction = 'addPoint' | 'close' | 'setCenter' | 'setRadius' | 'startHere'

export function crosshairAction(
  tool: AnnotationTool,
  placed: number,
  closes: boolean,
): CrosshairAction {
  if (tool === 'polygon' && closes) return 'close'
  if (tool === 'circle') return placed === 0 ? 'setCenter' : 'setRadius'
  if (tool === 'isochrone') return 'startHere'
  return 'addPoint'
}
