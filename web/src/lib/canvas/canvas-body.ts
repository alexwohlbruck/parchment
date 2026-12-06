import { MARKER_PLATE_SIZE } from '@/lib/map-marker/marker-metrics.mjs'
import type { MarkerShape } from '@/lib/map-marker/marker-shape'
import type {
  AnnotationStrokeCap,
  AnnotationStrokeStyle,
  CanvasAnnotation,
  CanvasBody,
  CanvasCamera,
  CanvasGroup,
  CanvasLayer,
  CanvasMapSettings,
} from '@/types/canvas.types'
import { addToStack, removeFromStack } from '@/lib/canvas/canvas-stack'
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

export function patchAnnotation(
  body: CanvasBody,
  id: string,
  patch: Partial<CanvasAnnotation>,
): CanvasBody {
  return {
    ...body,
    annotations: (body.annotations ?? []).map(annotation =>
      annotation.id === id ? { ...annotation, ...patch } : annotation,
    ),
  }
}

export function removeAnnotation(body: CanvasBody, id: string): CanvasBody {
  return removeFromStack(
    {
      ...body,
      annotations: (body.annotations ?? []).filter(a => a.id !== id),
    },
    id,
  )
}

export function patchLayer(
  body: CanvasBody,
  id: string,
  patch: Partial<CanvasLayer>,
): CanvasBody {
  return {
    ...body,
    layers: body.layers.map(l =>
      l.id === id ? ({ ...l, ...patch } as CanvasLayer) : l,
    ),
  }
}

export function removeLayer(body: CanvasBody, id: string): CanvasBody {
  return removeFromStack(
    { ...body, layers: body.layers.filter(l => l.id !== id) },
    id,
  )
}

/**
 * Put something new where the user is working. A folded destination is opened
 * on the way — a mark that files itself out of sight reads as a mark lost.
 */
export function fileInDestination(
  next: CanvasBody,
  id: string,
  destination: string | null,
): CanvasBody {
  const filed = addToStack(next, id, destination)
  if (!destination) return filed
  return {
    ...filed,
    groups: (filed.groups ?? []).map(group =>
      group.id === destination ? { ...group, collapsed: false } : group,
    ),
  }
}

export function addLayer(
  body: CanvasBody,
  layer: CanvasLayer,
  destination: string | null,
): CanvasBody {
  return fileInDestination(
    { ...body, layers: [...body.layers, layer] },
    layer.id,
    destination,
  )
}

export function addAnnotation(
  body: CanvasBody,
  annotation: CanvasAnnotation,
  destination: string | null,
): CanvasBody {
  return fileInDestination(
    { ...body, annotations: [...(body.annotations ?? []), annotation] },
    annotation.id,
    destination,
  )
}

export function patchGroup(
  body: CanvasBody,
  id: string,
  patch: Partial<CanvasGroup>,
): CanvasBody {
  return {
    ...body,
    groups: (body.groups ?? []).map(group =>
      group.id === id ? { ...group, ...patch } : group,
    ),
  }
}

export function addGroup(
  body: CanvasBody,
  group: CanvasGroup,
  destination: string | null,
): CanvasBody {
  return fileInDestination(
    { ...body, groups: [...(body.groups ?? []), group] },
    group.id,
    destination,
  )
}

export function setMapSettings(
  body: CanvasBody,
  mapSettings: CanvasMapSettings | undefined,
): CanvasBody {
  return { ...body, mapSettings }
}

/** Absent means the canvas opens fitted to whatever is on it. */
export function setCamera(
  body: CanvasBody,
  camera: CanvasCamera | undefined,
): CanvasBody {
  const { camera: _previous, ...rest } = body
  return camera ? { ...rest, camera } : rest
}
