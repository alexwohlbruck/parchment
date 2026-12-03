import { MARKER_PLATE_SIZE } from '@/lib/map-marker/marker-metrics.mjs'
import type { MarkerShape } from '@/lib/map-marker/marker-shape'
import type { AnnotationStrokeCap, AnnotationStrokeStyle, CanvasBody } from '@/types/canvas.types'
import { plainClone } from '@/lib/clone'

/** What a mark is drawn as when it has not been told otherwise. */
export const ANNOTATION_STYLE_DEFAULTS = {
  strokeWidth: 3,
  strokeOpacity: 1,
  strokeStyle: 'solid' as AnnotationStrokeStyle,
  strokeCap: 'round' as AnnotationStrokeCap,
  fillOpacity: 0.18,
  markerSize: MARKER_PLATE_SIZE / 2,
  markerShape: 'disc' as MarkerShape,
  labelSize: 12,
} as const

/**
 * A new id for something on a canvas, prefixed by what it is: `cl` a layer,
 * `cg` a group, `an` a mark.
 *
 * The prefix is what makes an id read in a document, in a map layer id or in
 * a log say what it belongs to — so it is worth there being one place that
 * mints them rather than the same expression written out wherever something
 * new is made.
 */
export function newCanvasId(kind: 'cl' | 'cg' | 'an'): string {
  return `${kind}-${Math.random().toString(36).slice(2, 10)}`
}

/** An empty body, so callers never have to null-check the layer list. */
export function emptyCanvasBody(): CanvasBody {
  return { layers: [], annotations: [] }
}

/**
 * A detached copy of a canvas body, for the editor to mutate freely.
 *
 * JSON rather than `structuredClone`: bodies come out of a Pinia store, so
 * they arrive as Vue reactive proxies, and `structuredClone` refuses those
 * outright (DataCloneError). A body is plain JSON by construction — it has to
 * be, it round-trips through the API — so this loses nothing.
 */
export function cloneCanvasBody(body: CanvasBody | null | undefined): CanvasBody {
  if (!body) return emptyCanvasBody()
  const clone = plainClone(body)
  // Canvases written before annotations existed have no bucket for them.
  if (!clone.annotations) clone.annotations = []
  return clone
}
