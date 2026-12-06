/**
 * What on a canvas is under the pointer: one of its marks, or a feature of
 * one of its layers. Also gives anything pickable a pointer cursor, so the map
 * says what can be clicked before it is.
 */

import { onScopeDispose, toValue, watch, type MaybeRefOrGetter } from 'vue'
import type { Position } from 'geojson'
import { useDrawingSurface } from '@/composables/canvas/useDrawingSurface'
import { useMapStore } from '@/stores/map/map.store'
import {
  canvasLayerForMapLayer,
  INSPECTABLE_KINDS,
} from '@/lib/canvas/feature-inspection'
import { scopedId } from '@/lib/canvas/render/layer-plans'
import type { CanvasBody, CanvasLayer } from '@/types/canvas.types'

export type CanvasPick =
  | { kind: 'mark'; id: string }
  | {
      kind: 'feature'
      layer: CanvasLayer
      properties: Record<string, unknown>
      position: Position
    }

/** A finger needs a bigger target than a cursor. */
const hitRadius = () =>
  typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches
    ? 12
    : 5

/** Cursors that belong to something more specific than "clickable". */
const BUSY_CURSORS = new Set(['grab', 'grabbing', 'move', 'crosshair'])

export function useCanvasPicking(options: {
  /** The renderer's key — see `useCanvasRendering`. */
  key: string
  canvas: MaybeRefOrGetter<{ id: string; body: CanvasBody } | null | undefined>
  /** Whether hovering should offer a pointer. Off while a tool is armed. */
  hover: MaybeRefOrGetter<boolean>
}) {
  const surface = useDrawingSurface()
  const mapStore = useMapStore()

  function pickAt(position: Position): CanvasPick | null {
    const canvas = toValue(options.canvas)
    if (!canvas) return null
    const prefix = scopedId(options.key, canvas.id, '')
    const marks = new Set((canvas.body.annotations ?? []).map(a => a.id))
    const layers = canvas.body.layers.filter(layer =>
      INSPECTABLE_KINDS.includes(layer.kind),
    )

    for (const feature of surface.featuresAround(position, hitRadius())) {
      const layerId = feature.layer?.id
      if (!layerId?.startsWith(prefix)) continue
      const id = feature.properties?.id
      if (typeof id === 'string' && marks.has(id)) return { kind: 'mark', id }
      const layer = canvasLayerForMapLayer(layerId, prefix, layers)
      if (layer) {
        return {
          kind: 'feature',
          layer,
          properties: feature.properties ?? {},
          position,
        }
      }
    }
    return null
  }

  let frame = 0
  let queued: Position | null = null

  function onMove(event: { lngLat: { lng: number; lat: number } }) {
    queued = [event.lngLat.lng, event.lngLat.lat]
    if (frame) return
    frame = requestAnimationFrame(() => {
      frame = 0
      const cursor = surface.element()?.style.cursor ?? ''
      if (!queued || BUSY_CURSORS.has(cursor)) return
      if (pickAt(queued)) surface.setCursor('pointer')
      else surface.clearCursor('pointer')
    })
  }

  let attached: ReturnType<typeof surface.map> | undefined

  function detach() {
    if (frame) cancelAnimationFrame(frame)
    frame = 0
    attached?.off?.('mousemove', onMove as never)
    attached = undefined
    surface.clearCursor('pointer')
  }

  watch(
    () => [toValue(options.hover), mapStore.isMapReady] as const,
    ([hover]) => {
      detach()
      const map = surface.map()
      if (!hover || !map?.on) return
      map.on('mousemove', onMove as never)
      attached = map
    },
    { immediate: true },
  )

  onScopeDispose(detach)

  return { pickAt }
}
