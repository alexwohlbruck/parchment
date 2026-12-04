import { type Layer } from '@/types/map.types'

/**
 * `canvas-<key>-<canvasId>-<layerId>`, with a suffix for multi-layer kinds.
 * The key is what keeps two live renderers off each other's layers.
 */
export function scopedId(
  key: string,
  canvasId: string,
  layerId: string,
  suffix = '',
) {
  return `canvas-${key}-${canvasId}-${layerId}${suffix}`
}

export function toLayer(
  id: string,
  configuration: Record<string, unknown>,
  visible: boolean,
): Layer {
  return {
    id,
    name: id,
    showInLayerSelector: false,
    visible,
    order: 0,
    groupId: null,
    configuration: { ...configuration, id },
  } as unknown as Layer
}

export interface LayerPlan {
  /** Style-spec sources this layer needs, keyed by the id they go in under. */
  sources: Record<string, Record<string, unknown>>
  /** Map layers, each already pointing at a source id rather than a spec. */
  layers: Layer[]
}

export const EMPTY_PLAN: LayerPlan = { sources: {}, layers: [] }
