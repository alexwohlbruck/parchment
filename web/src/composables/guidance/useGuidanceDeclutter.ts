import { onScopeDispose, watch } from 'vue'
import type { Map as MaplibreMap } from 'maplibre-gl'
import { useMapStore } from '@/stores/map/map.store'
import { guidanceHiddenLayers, mutedWhileGuiding } from '@/lib/guidance/guidance-declutter'

/** Mutes the basemap's points of interest, stations and pins while guiding, and brings them back after. */
export function useGuidanceDeclutter(stationStep: () => boolean) {
  const strategy = useMapStore().getMapStrategy()
  const map = strategy?.mapInstance as MaplibreMap | undefined
  if (!strategy || !map) return
  if (strategy.muteForGuidance(true)) {
    onScopeDispose(() => strategy.muteForGuidance(false))
    return
  }
  const seen = new Set<string>()
  const muted = new Set<string>()

  // Muting leaves visibility alone, so the label settings keep working underneath and nothing reloads.
  const apply = () => {
    const added = map.getLayersOrder().filter(id => !seen.has(id))
    if (!added.length) return
    added.forEach(id => seen.add(id))
    const layers = added.map(id => map.getLayer(id)).filter(l => !!l).map(l => ({ id: l.id, type: l.type, sourceLayer: l.sourceLayer }))
    for (const id of guidanceHiddenLayers(layers)) {
      map.setLayerMuted(id, mutedWhileGuiding(id, stationStep()))
      muted.add(id)
    }
  }
  // A new style brings fresh layers under the same ids.
  const restyle = () => {
    seen.clear()
    muted.clear()
    apply()
  }
  apply()
  const stopStationWatch = watch(stationStep, step => {
    for (const id of muted) if (map.getLayer(id)) map.setLayerMuted(id, mutedWhileGuiding(id, step))
  })
  map.on('styledata', apply)
  map.on('style.load', restyle)

  onScopeDispose(() => {
    stopStationWatch()
    map.off('styledata', apply)
    map.off('style.load', restyle)
    for (const id of muted) if (map.getLayer(id)) map.setLayerMuted(id, false)
  })
}
