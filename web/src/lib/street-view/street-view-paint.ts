import { adjustLightness } from '@/lib/color/color-convert'
import { plainClone } from '@/lib/clone'
import { LayerType, type Layer } from '@/types/map.types'

/** A street-view coverage layer's paint in the theme's primary: a brighter fill inside a darker outline. */
export function streetViewPaint(configuration: any, primary: string) {
  const fill = adjustLightness(primary, 8)
  const stroke = adjustLightness(primary, -18)
  const paint: any = { ...(configuration?.paint || {}) }
  if (configuration.type === 'circle') {
    paint['circle-color'] = fill
    paint['circle-opacity'] = paint['circle-opacity'] ?? 0.85
    paint['circle-stroke-color'] = stroke
    paint['circle-stroke-width'] = paint['circle-stroke-width'] ?? 1.5
    paint['circle-stroke-opacity'] = paint['circle-stroke-opacity'] ?? 0.9
    paint['circle-emissive-strength'] = paint['circle-emissive-strength'] ?? 1
  }
  if (configuration.type === 'line') {
    paint['line-color'] = stroke
    paint['line-opacity'] = paint['line-opacity'] ?? 0.8
    paint['line-emissive-strength'] = paint['line-emissive-strength'] ?? 1
  }
  return paint
}

/** A copy of a street-view layer painted for the theme; any other layer as it is. */
export function themedStreetViewLayer(layer: Layer, primary: () => string): Layer {
  if (layer.type !== LayerType.STREET_VIEW) return layer
  const cloned = plainClone(layer)
  cloned.configuration.paint = streetViewPaint(cloned.configuration, primary())
  return cloned
}
