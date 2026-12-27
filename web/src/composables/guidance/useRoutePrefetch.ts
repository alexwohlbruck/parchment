import { onScopeDispose, watch } from 'vue'
import type { Map as MaplibreMap } from 'maplibre-gl'
import { travelModeAt } from '@/lib/guidance/guidance-display'
import { createResselRoutePrefetch, createRoutePrefetch } from '@/services/guidance/route-prefetch.service'
import type { ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { useMapStore } from '@/stores/map/map.store'
import { MapEngine } from '@/types/map.types'

function prefetchFor(strategy: ReturnType<ReturnType<typeof useMapStore>['getMapStrategy']>) {
  if (strategy?.options.engine === MapEngine.RESSEL) return createResselRoutePrefetch(strategy.mapInstance as ResselMapFacade)
  const map = strategy?.mapInstance as MaplibreMap | undefined
  return typeof map?.getLayersOrder === 'function' ? createRoutePrefetch(map) : null
}

/** Keeps the map tiles along the road ahead fetched while a route is being followed. */
export function useRoutePrefetch() {
  const guidance = useGuidanceStore()
  const prefetch = prefetchFor(useMapStore().getMapStrategy())
  if (!prefetch) return

  const stop = watch(
    () => (guidance.kind === 'route' ? guidance.progress?.puck.s : undefined),
    s => {
      const route = guidance.route
      if (s == null || !route) return prefetch.stop()
      prefetch.update(route, s, travelModeAt(route, s))
    },
    { immediate: true },
  )

  onScopeDispose(() => {
    stop()
    prefetch.stop()
  })
}
