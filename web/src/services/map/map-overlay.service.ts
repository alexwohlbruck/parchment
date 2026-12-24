import { useMapService } from '@/services/map/map.service'

export interface OverlayLayer {
  id: string
  type: string
  source: string
  layout?: object
  paint?: object
}

export interface OverlayContent {
  /** GeoJSON by source id. */
  sources: Record<string, unknown>
  /** Sources whose lines carry a `line-gradient`. */
  gradientSources?: string[]
  /** Bottom to top. */
  layers: OverlayLayer[]
}

/**
 * A feature's own GeoJSON layers on the map. `content` is read when the layers
 * go up. Every call does nothing while there is no map, or on an engine that
 * draws no style layers.
 */
export function useMapOverlay(content: () => OverlayContent) {
  const mapService = useMapService()

  function styledMap() {
    const map = mapService.mapStrategy?.mapInstance
    return map?.getStyle?.() ? map : null
  }

  return {
    /** Puts up whatever is not up yet. */
    add() {
      const map = styledMap()
      if (!map) return
      const { sources, layers, gradientSources = [] } = content()
      for (const [id, data] of Object.entries(sources)) {
        if (map.getSource(id)) continue
        map.addSource(id, { type: 'geojson', data, ...(gradientSources.includes(id) && { lineMetrics: true }) })
      }
      for (const layer of layers) if (!map.getLayer(layer.id)) map.addLayer(layer)
    },
    setData(source: string, data: unknown) {
      styledMap()?.getSource(source)?.setData(data)
    },
    /** Sets a paint property on each layer named that is up. */
    paint(property: string, values: Record<string, unknown>) {
      const map = styledMap()
      if (!map) return
      for (const [id, value] of Object.entries(values)) {
        if (map.getLayer(id)) map.setPaintProperty(id, property, value)
      }
    },
    show(id: string, visible: boolean) {
      const map = styledMap()
      if (map?.getLayer(id)) map.setLayoutProperty(id, 'visibility', visible ? 'visible' : 'none')
    },
    /** Moves a layer just under another, or to the top when that one is not up. */
    moveBelow(id: string, other?: string) {
      const map = styledMap()
      if (map?.getLayer(id)) map.moveLayer(id, other && map.getLayer(other) ? other : undefined)
    },
    remove() {
      const map = styledMap()
      if (!map) return
      const { sources, layers } = content()
      for (const { id } of [...layers].reverse()) if (map.getLayer(id)) map.removeLayer(id)
      for (const id of Object.keys(sources)) if (map.getSource(id)) map.removeSource(id)
    },
  }
}
