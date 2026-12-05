/**
 * Reshaping a mark after it has been made.
 *
 * Selecting a mark puts handles on its joints: drag one to move it, drag a
 * midpoint to add one, double-click one to take it out. Dragging the mark
 * anywhere else picks the whole thing up. What moves is the
 * positions that were clicked, never the geometry they imply — so a rectangle
 * stays a rectangle when a corner moves, and a circle stays round.
 *
 * The drag is painted on the overlay rather than written to the canvas each
 * frame, and the mark is held out of the map's style for as long as it lasts,
 * so a reshape costs the style two updates: one when it starts, one when it
 * lands.
 */

import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import type { Position } from 'geojson'
import { useDrawingSurface } from '@/composables/canvas/useDrawingSurface'
import {
  snapWaypointsToPath,
} from '@/services/directions/route-snapping.service'
import { SUPERSEDED, useLatestRequest } from '@/composables/useLatestRequest'
import { fetchIsochroneBands } from '@/services/directions/isochrone.service'
import { contourDurations } from '@/lib/directions/isochrone'
import type { IsochroneMode } from '@server/types/isochrone.types'
import type { CanvasAnnotation } from '@/types/canvas.types'
import type {
  OverlayHandle,
  OverlayScene,
} from '@/composables/canvas/useDrawOverlay'
import {
  distancePx,
  INSERT_THRESHOLD_PX,
  VERTEX_NEAR_PX,
} from '@/lib/measure/measure'
import { annotationFeature } from '@/lib/canvas/annotation-features'
import { isTextTool } from '@/lib/canvas/annotation-tools'
import {
  annotationMidpoints,
  annotationNodes,
  insertNode,
  moveNode,
  removeNode,
  translateAnnotation,
  type AnnotationNode,
} from '@/lib/canvas/annotation-nodes'
import {
  annotationStyle,
  DEFAULT_ANNOTATION_COLOR,
} from '@/lib/canvas/annotation-style'
import { themeColorToHex } from '@/lib/color/theme-color'

/**
 * How close the pointer has to be to catch a handle. Shared with the measure
 * tool, so picking up a vertex feels the same wherever you do it — and a
 * midpoint is given a little more room, since it is a smaller target.
 */
const GRAB_PX = VERTEX_NEAR_PX
const MIDPOINT_GRAB_PX = INSERT_THRESHOLD_PX

type Grab = AnnotationNode & { pointerId: number }

/** The whole mark, picked up at `from`. */
type Carry = { from: Position; pointerId: number }

/** How far from its stroke a mark can still be picked up, in pixels. */
const CARRY_PX = 4

export function useAnnotationEditing(options: {
  annotations: Ref<CanvasAnnotation[]>
  selectedId: Ref<string | null>
  /** False while a drawing tool is armed — clicks belong to the tool then. */
  enabled: Ref<boolean>
  onChange: (id: string, patch: Partial<CanvasAnnotation>) => void
  /** Double-clicking a text mark or note opens it for typing. */
  onEditText?: (id: string) => void
}) {
  const surface = useDrawingSurface()

  /**
   * A route's path and an isochrone's reach both have to be asked for again
   * when their origin moves, and a drag asks repeatedly — so each keeps only
   * its newest ask. See `useLatestRequest`.
   */
  const snapping = useLatestRequest('failed to re-snap a route')
  const reaching = useLatestRequest('failed to move an isochrone')

  /** The live position of the handle being dragged, before it is written. */
  const dragging = ref<Grab | null>(null)
  const carrying = ref<Carry | null>(null)
  const dragPosition = ref<Position | null>(null)
  /** The handle under the pointer, so it can grow before it is grabbed. */
  const hovered = ref<number | null>(null)

  const selected = computed(
    () =>
      options.annotations.value.find(a => a.id === options.selectedId.value) ??
      null,
  )

  /** The mark as it looks right now, drag included. */
  const edited = computed<CanvasAnnotation | null>(() => {
    const annotation = selected.value
    if (!annotation) return null
    const to = dragPosition.value
    if (carrying.value && to) {
      return { ...annotation, ...translateAnnotation(annotation, carrying.value.from, to) }
    }
    const grab = dragging.value
    if (!grab || !to) return annotation
    const moved = { ...annotation, ...moveNode(annotation, grab, to) }

    // An isochrone's shape comes from the engine, so a moved origin has no
    // new shape until it answers. Carrying the old one along under the
    // pointer is the honest preview: the right size, in the right place.
    if (moved.tool === 'isochrone' && annotation.positions[0]) {
      moved.isochrone = translateAnnotation(annotation, annotation.positions[0], to).isochrone
    }
    return moved
  })

  const isDragging = computed(() => !!dragging.value || !!carrying.value)

  // Words have no joints to reshape: they are picked up whole.
  const nodes = computed<AnnotationNode[]>(() =>
    edited.value && !isTextTool(edited.value.tool)
      ? annotationNodes(edited.value)
      : [],
  )
  const midpoints = computed(() =>
    // Adding a vertex mid-drag would fight the drag itself.
    edited.value && !isDragging.value ? annotationMidpoints(edited.value) : [],
  )

  /**
   * What the overlay paints for a selected mark. Null unless there is one, so
   * a canvas with nothing selected costs nothing.
   */
  const scene = computed<OverlayScene | null>(() => {
    if (!options.enabled.value || !edited.value) return null
    // Resolved to hex: the overlay paints on a 2D canvas, which silently
    // ignores a palette name such as 'ruby' as a strokeStyle.
    const color = themeColorToHex(edited.value.color ?? DEFAULT_ANNOTATION_COLOR)
    // What the map draws it as, so it doesn't change thickness on the way.
    const style = annotationStyle(edited.value, themeColorToHex)
    const handles: OverlayHandle[] = [
      ...nodes.value.map((node, index) => ({
        position: node.position,
        kind: node.kind === 'radius' ? ('radius' as const) : ('vertex' as const),
        active: hovered.value === index || dragging.value?.index === node.index,
      })),
      ...midpoints.value.map(midpoint => ({
        position: midpoint.position,
        kind: 'midpoint' as const,
      })),
    ]
    return {
      // Only drawn while the mark is held out of the style, so it isn't
      // painted twice.
      shape: isDragging.value
        ? annotationFeature(edited.value, themeColorToHex)
        : null,
      color,
      width: style.strokeWidth,
      cap: style.strokeCap,
      guide: null,
      handles,
    }
  })

  /** The mark the map must not draw, because the overlay is drawing it. */
  const suppressedId = computed(() =>
    isDragging.value ? (selected.value?.id ?? null) : null,
  )

  type Hit =
    | { kind: 'node'; node: AnnotationNode; nodeIndex: number }
    | { kind: 'midpoint'; midpoint: { index: number; position: Position } }

  /**
   * Which handle, if any, is within grabbing distance of a screen point.
   *
   * The nearest wins rather than the first found: handles can sit on top of
   * one another — a small circle's radius is barely off its centre — and
   * taking them in order would make one of them impossible to pick up.
   * Vertices are tried before midpoints, since a midpoint is only an offer.
   */
  function hitTest(at: { x: number; y: number }): Hit | null {
    const map = surface.map()
    if (!map?.project) return null
    // Called on the map, not detached: the engine reads its own state off `this`.
    const distance = (position: Position) => distancePx(map.project!(position), at)

    let closest: { index: number; away: number } | null = null
    nodes.value.forEach((node, index) => {
      const away = distance(node.position)
      if (away <= GRAB_PX && (!closest || away < closest.away)) {
        closest = { index, away }
      }
    })
    if (closest) {
      const { index } = closest as { index: number }
      return { kind: 'node', node: nodes.value[index], nodeIndex: index }
    }

    const midpoint = midpoints.value.find(
      candidate => distance(candidate.position) <= MIDPOINT_GRAB_PX,
    )
    if (midpoint) return { kind: 'midpoint', midpoint }
    return null
  }

  function onPointerDown(event: PointerEvent) {
    if (!options.enabled.value || !selected.value) return
    const at = surface.pointAt(event)
    const hit = at && hitTest(at)
    const pickedUp = !hit && isOverSelected(event)
    if (!hit && !pickedUp) return

    // The map would otherwise start panning under the drag.
    event.preventDefault()
    event.stopPropagation()
    surface.setPanning(false)

    if (pickedUp) {
      carrying.value = { from: pickedUp, pointerId: event.pointerId }
      dragPosition.value = pickedUp
    } else if (hit!.kind === 'midpoint') {
      // Dragging a midpoint turns it into a real vertex, and then drags that.
      const annotation = selected.value
      options.onChange(
        annotation.id,
        insertNode(annotation, hit!.midpoint.index, hit!.midpoint.position),
      )
      dragging.value = {
        index: hit!.midpoint.index,
        position: hit!.midpoint.position,
        kind: 'vertex',
        pointerId: event.pointerId,
      }
      dragPosition.value = hit!.midpoint.position
    } else if (hit!.kind === 'node') {
      dragging.value = { ...hit!.node, pointerId: event.pointerId }
      dragPosition.value = hit!.node.position
    }

    surface.setCursor('grabbing')
    // Capture so the release still arrives if the pointer leaves the window
    // mid-drag. Without it a drag let go outside the page never ends, and the
    // mark stays held out of the style — invisible until the page reloads.
    try {
      surface.element()?.setPointerCapture(event.pointerId)
    } catch {
      // Capture is a nicety; the window listeners below are the guarantee.
    }
    window.addEventListener('pointermove', onPointerMove)
    window.addEventListener('pointerup', onPointerUp)
    window.addEventListener('pointercancel', onPointerUp)
    window.addEventListener('blur', endDrag)
  }

  /** Where the pointer is on the ground, if it is over the selected mark. */
  function isOverSelected(event: PointerEvent): Position | null {
    const id = selected.value?.id
    const at = surface.positionAt(event)
    if (!id || !at) return null
    return surface.idsAround(at, CARRY_PX).includes(id) ? at : null
  }

  function activePointer() {
    return dragging.value?.pointerId ?? carrying.value?.pointerId
  }

  function onPointerMove(event: PointerEvent) {
    if (event.pointerId !== activePointer()) return
    dragPosition.value = surface.positionAt(event) ?? dragPosition.value
  }

  /** Hovering a handle without pressing, so it can say it is grabbable. */
  function onHoverMove(event: PointerEvent) {
    if (isDragging.value) return
    if (!options.enabled.value || !selected.value) {
      hovered.value = null
      return
    }
    const at = surface.pointAt(event)
    if (!at) return
    const hit = hitTest(at)
    hovered.value = hit?.kind === 'node' ? hit.nodeIndex : null
    // A handle you can pick up should look like one, and so should the mark.
    if (hit) {
      surface.setCursor('grab')
      return
    }
    surface.clearCursor('grab')
    if (isOverSelected(event)) surface.setCursor('move')
    else surface.clearCursor('move')
  }

  /** Put everything back, whether the drag finished or was taken away. */
  function endDrag():
    | { annotation: CanvasAnnotation; grab: Grab | null; carry: Carry | null; to: Position }
    | null {
    const grab = dragging.value
    const carry = carrying.value
    const pointerId = activePointer()
    window.removeEventListener('pointermove', onPointerMove)
    window.removeEventListener('pointerup', onPointerUp)
    window.removeEventListener('pointercancel', onPointerUp)
    window.removeEventListener('blur', endDrag)
    surface.setPanning(true)
    surface.setCursor('')
    if (pointerId !== undefined) {
      try {
        surface.element()?.releasePointerCapture(pointerId)
      } catch {
        // Already released, or never captured.
      }
    }

    const annotation = selected.value
    const to = dragPosition.value
    dragging.value = null
    carrying.value = null
    dragPosition.value = null
    if ((!grab && !carry) || !annotation || !to) return null
    return { annotation, grab, carry, to }
  }

  async function onPointerUp(event: PointerEvent) {
    if (!isDragging.value || event.pointerId !== activePointer()) return
    const finished = endDrag()
    if (!finished) return
    const { annotation, grab, carry, to } = finished

    if (carry && to[0] === carry.from[0] && to[1] === carry.from[1]) return
    const patch = carry
      ? translateAnnotation(annotation, carry.from, to)
      : moveNode(annotation, grab!, to)
    options.onChange(annotation.id, patch)

    // A route's path and an isochrone's reach both come from the engine, so
    // both have to be asked for again once their origin has moved.
    if (annotation.tool === 'route' && patch.positions) {
      await resnap({ ...annotation, ...patch })
    }
    if (annotation.tool === 'isochrone' && patch.positions) {
      await refetchIsochrone({ ...annotation, ...patch })
    }
  }

  /**
   * The reachable area for a moved origin.
   *
   * Until it lands the mark keeps the shape it had, which is wrong for the
   * new origin but better than blanking — the same reason a route holds its
   * old path while a new one is on the way.
   */
  async function refetchIsochrone(annotation: CanvasAnnotation) {
    const origin = annotation.positions[0]
    const previous = annotation.isochrone
    if (!origin || !previous) return

    const answer = await reaching.run(signal =>
      fetchIsochroneBands({
        origin: { lng: origin[0], lat: origin[1] },
        mode: previous.mode as IsochroneMode,
        durations: contourDurations(previous.minutes, 1),
        signal,
      }),
    )
    if (!answer || answer === SUPERSEDED) return
    const geometry = answer.bands[answer.bands.length - 1]?.geometry
    if (!geometry) return

    options.onChange(annotation.id, {
      isochrone: {
        ...previous,
        geometry:
          geometry.type === 'Polygon'
            ? geometry.coordinates
            : geometry.coordinates.flat(),
      },
    })
  }

  /** Double-clicking a vertex takes it out, if the shape can spare it. */
  function onDoubleClick(event: PointerEvent) {
    if (!options.enabled.value || !selected.value) return
    if (isTextTool(selected.value.tool)) {
      event.preventDefault()
      event.stopPropagation()
      options.onEditText?.(selected.value.id)
      return
    }
    const at = surface.pointAt(event)
    const hit = at && hitTest(at)
    if (hit?.kind !== 'node' || hit.node.kind === 'radius') return

    const patch = removeNode(selected.value, hit.node.index)
    if (!patch) return
    event.preventDefault()
    event.stopPropagation()
    options.onChange(selected.value.id, patch)
    if (selected.value.tool === 'route') {
      void resnap({ ...selected.value, ...patch })
    }
  }

  async function resnap(annotation: CanvasAnnotation) {
    const mode = annotation.routed?.mode ?? 'walking'
    const path = await snapping.run(signal =>
      snapWaypointsToPath({
        waypoints: annotation.positions.map(([lng, lat]) => ({ lat, lng })),
        mode,
        signal,
      }),
    )
    if (!path || path === SUPERSEDED) return
    options.onChange(annotation.id, {
      routed: {
        geometry: path.geometry,
        mode,
        distance: path.stats.distance,
        duration: path.stats.duration,
      },
    })
  }

  /**
   * Listening in the capture phase, on the container rather than the canvas:
   * the map's own drag handler is on the same element, and a handle has to
   * win the press before panning starts.
   */
  function listen(active: boolean) {
    const canvas = surface.element()
    if (!canvas) return
    canvas.removeEventListener('pointerdown', onPointerDown, true)
    canvas.removeEventListener('pointermove', onHoverMove)
    canvas.removeEventListener('dblclick', onDoubleClick as EventListener, true)
    if (!active) return
    canvas.addEventListener('pointerdown', onPointerDown, true)
    canvas.addEventListener('pointermove', onHoverMove)
    canvas.addEventListener('dblclick', onDoubleClick as EventListener, true)
  }

  watch(
    () => options.enabled.value && !!selected.value,
    active => listen(active),
    { immediate: true },
  )

  onScopeDispose(() => {
    listen(false)
    endDrag()
  })

  return { scene, suppressedId, isDragging }
}
