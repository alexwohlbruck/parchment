import { computed, shallowRef } from 'vue'
import { useMapService } from '@/services/map/map.service'
import { ensureMerged, ensureRegions, proxyBase, type PortolanMerged } from '@/services/transit/portolan/portolan-client.service'
import { useLayersStore } from '@/stores/layers/layers.store'
import { withElevationFormat } from '@/lib/map-elevation/elevated-lines'
import { api } from '@/lib/api'
import { buildMapStyle } from '@/lib/map-style/build'
import { TERRAIN_SOURCE_ID, terrainSource } from '@/lib/map-style/terrain'
import { BASEMAP_OPTION_ID, buildLayerOptions, type StyleSourceSpec } from '@/lib/offline/layer-options'
import { resselSources } from '@/lib/offline/ressel-area'
import { useMapStore } from '@/stores/map/map.store'
import { MapEngine } from '@/types/map.types'
import type { ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import type { ResselSource } from '@/types/ressel.types'
import type { StyleSpecification } from 'maplibre-gl'
import type { PortolanIndexEntry } from '@/types/portolan.types'

/** Every font stack the style's labels name, as MapLibre asks for them. */
function fontstacks(layers: any[]): string[] {
  const stacks = new Set<string>()
  const visit = (value: unknown) => {
    if (!Array.isArray(value)) return
    if (value.length && value.every(v => typeof v === 'string') && value[0] !== 'literal') {
      stacks.add(value.join(','))
      return
    }
    value.forEach(visit)
  }
  for (const layer of layers) visit(layer.layout?.['text-font'])
  return [...stacks]
}

/** MapLibre's own style, for an engine that has none: a saved area always holds the basemap both can draw. */
function basemapStyle(terrain: boolean): StyleSpecification {
  const style = buildMapStyle({ tileServerUrl: tileRoot(), theme: 'light' })
  return terrain ? { ...style, sources: { ...style.sources, [TERRAIN_SOURCE_ID]: terrainSource() } } : style
}

/** What the running engine draws from; nothing while it has no graphics to ask. */
function drawnFrom({ engine }: Partial<ResselMapFacade>): ResselSource[] {
  try {
    return engine?.sources?.() ?? []
  } catch {
    return []
  }
}

const tileRoot = () => `${api.defaults.baseURL}/proxy/barrelman`

/**
 * What the download sheet can offer, read from the map as it is drawn now.
 * `savedForRessel`: the area being edited was saved with the Ressel engine.
 */
export function useOfflineLayerOptions(savedForRessel = false) {
  const mapService = useMapService()
  const mapStore = useMapStore()
  const layersStore = useLayersStore()

  const feeds = shallowRef<PortolanIndexEntry[]>([])
  void ensureRegions().then(list => (feeds.value = list))
  const merged = shallowRef<PortolanMerged[]>([])
  void ensureMerged().then(m => (merged.value = m))

  const mayUseRessel = mapService.canUseResselEngine
  const onRessel = computed(() => mayUseRessel.value && mapStore.settings.engine === MapEngine.RESSEL)
  const forRessel = computed(() => onRessel.value || (mayUseRessel.value && savedForRessel))

  const options = computed(() => {
    const map = mapService.isMapReady.value ? mapService.mapStrategy?.mapInstance : null
    const style = onRessel.value ? map && basemapStyle(mapStore.settings.terrain3d) : map?.getStyle?.()
    if (!map || !style) return []

    // A TileJSON source only knows its tiles once loaded, so ask the live source.
    const styleSources: Record<string, StyleSourceSpec> = {}
    for (const [id, spec] of Object.entries(style.sources ?? {})) {
      const live = (map.getSource(id) as { tiles?: unknown } | undefined)?.tiles
      const declared = (spec as { tiles?: unknown }).tiles
      const tiles = [live, declared].find(Array.isArray) as string[] | undefined
      styleSources[id] = { ...(spec as StyleSourceSpec), tiles }
    }

    const offered = buildLayerOptions({
      styleSources,
      glyphs: style.glyphs,
      sprite: typeof style.sprite === 'string' ? style.sprite : undefined,
      fontstacks: fontstacks(style.layers ?? []),
      layers: layersStore.userLayers,
      groups: layersStore.allLayerGroups,
      portolan: { base: proxyBase(), feeds: feeds.value, merged: merged.value, tileQuery: withElevationFormat },
    })
    if (!forRessel.value) return offered
    const own = resselSources(tileRoot(), onRessel.value ? drawnFrom(map as unknown as Partial<ResselMapFacade>) : [])
    return offered.map(option => (option.id === BASEMAP_OPTION_ID ? { ...option, sources: [...option.sources, ...own] } : option))
  })

  const visibleIds = computed(() => {
    const ids = new Set<string>()
    for (const group of layersStore.allLayerGroups) if (group.visible) ids.add(group.id)
    for (const layer of layersStore.userLayers) if (layer.visible) ids.add(layer.id)
    return ids
  })

  return { options, visibleIds, forRessel }
}
