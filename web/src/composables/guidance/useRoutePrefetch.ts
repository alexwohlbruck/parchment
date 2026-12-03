import { onScopeDispose, watch } from 'vue'
import type { Map as MaplibreMap } from 'maplibre-gl'
import { travelModeAt } from '@/lib/guidance/guidance-display'
import { createRoutePrefetch } from '@/services/guidance/route-prefetch.service'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { useMapStore } from '@/stores/map/map.store'

/** Keeps the map tiles along the road ahead fetched while a route is being followed. */
export function useRoutePrefetch() {
  const guidance = useGuidanceStore()
  const map = useMapStore().getMapStrategy()?.mapInstance as MaplibreMap | undefined
  if (!map || typeof map.getLayersOrder !== 'function') return
  const prefetch = createRoutePrefetch(map)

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
