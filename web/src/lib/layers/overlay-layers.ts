import type { FlavorId } from '@/lib/map-style/tokens'
import { mapboxLayerToMaplibreLayer } from '@/lib/map/style/mapbox-style-compat'
import { themedStreetViewLayer } from '@/lib/street-view/street-view-paint'
import { MapEngine, NON_OVERLAY_LAYER_TYPES, type Layer } from '@/types/map.types'

/** Whether a layer is drawn as a style overlay on this engine, rather than by its own service or not at all. */
export function isOverlayLayer(layer: Pick<Layer, 'type' | 'engine'>, engine: MapEngine): boolean {
  if (NON_OVERLAY_LAYER_TYPES.has(layer.type)) return false
  // Ressel reads a layer the way MapLibre does, so one made for MapLibre is made for it too.
  const reads = engine === MapEngine.RESSEL ? MapEngine.MAPLIBRE : engine
  return !layer.engine?.length || layer.engine.includes(engine) || layer.engine.includes(reads)
}

/** A layer's MapLibre configuration, painted for the theme; `primary` is read only for street imagery. */
export function maplibreOverlayConfiguration(layer: Layer, { dark, primary }: { dark: boolean; primary: () => string }) {
  return mapboxLayerToMaplibreLayer(themedStreetViewLayer(layer, primary), dark).configuration
}

/** Each MapLibre overlay's configuration in both flavors, keyed by template id. */
export function overlayConfigurations(
  templates: readonly (Layer & { templateId: string })[],
  primary: Record<FlavorId, string>,
): Record<string, Record<FlavorId, Layer['configuration']>> {
  return Object.fromEntries(
    templates
      .filter(t => isOverlayLayer(t, MapEngine.MAPLIBRE))
      .map(t => [
        t.templateId,
        {
          light: maplibreOverlayConfiguration(t, { dark: false, primary: () => primary.light }),
          dark: maplibreOverlayConfiguration(t, { dark: true, primary: () => primary.dark }),
        },
      ]),
  )
}
