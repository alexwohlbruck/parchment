/**
 * The popup a clicked canvas feature opens: which feature, where, and what it
 * says about itself.
 */

import { shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import type { Position } from 'geojson'
import { storeToRefs } from 'pinia'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { inspectFeature, type InspectedRow } from '@/lib/canvas/feature-inspection'
import type { CanvasPick } from '@/composables/canvas/useCanvasPicking'
import type { CanvasAnnotation, CanvasLayer } from '@/types/canvas.types'

export interface Inspected {
  position: Position
  title: string
  /** Where it came from: the layer's name, or what kind of mark it is. */
  source: string
  rows: InspectedRow[]
}

export function useCanvasInspection(options: {
  /** A saved place's name, for collection features, which carry only an id. */
  placeName?: (id: string) => string | undefined
} = {}) {
  const { t, locale } = useI18n()
  const { layers: libraryLayers } = storeToRefs(useLayersStore())
  const { collections } = storeToRefs(useCollectionsStore())

  const inspected = shallowRef<Inspected | null>(null)

  function layerName(layer: CanvasLayer): string {
    if ('name' in layer && layer.name) return layer.name
    if (layer.kind === 'library') {
      return libraryLayers.value.find(l => l.id === layer.layerId)?.name ?? ''
    }
    if (layer.kind === 'collection') {
      return collections.value.find(c => c.id === layer.collectionId)?.name ?? ''
    }
    return ''
  }

  function inspect(pick: Extract<CanvasPick, { kind: 'feature' }>) {
    const source = layerName(pick.layer)
    if (pick.layer.kind === 'collection') {
      const id = String(pick.properties.id ?? '')
      inspected.value = {
        position: pick.position,
        title: options.placeName?.(id) ?? t('canvases.inspect.place'),
        source,
        rows: [],
      }
      return
    }
    const details = inspectFeature(pick.properties, {
      locale: locale.value,
      yes: t('canvases.inspect.yes'),
      no: t('canvases.inspect.no'),
    })
    inspected.value = {
      position: pick.position,
      title: details.title ?? source,
      source: details.title ? source : '',
      rows: details.rows,
    }
  }

  /** A mark with a name, for a reader who can't open its row. */
  function inspectMark(annotation: CanvasAnnotation, position: Position) {
    if (!annotation.label) {
      close()
      return
    }
    inspected.value = {
      position,
      title: annotation.label,
      source: t(`canvases.toolbar.tools.${annotation.tool}`),
      rows: [],
    }
  }

  function close() {
    inspected.value = null
  }

  return { inspected, inspect, inspectMark, close }
}
