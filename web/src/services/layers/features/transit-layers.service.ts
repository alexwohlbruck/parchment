/**
 * Transit Layers Service
 *
 * Handles transit-specific layer operations including bulk visibility toggles
 * and transit stop click handlers for navigation.
 */

import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import { mapPoiClickPolicy } from '@/lib/map/interaction/map-poi-interaction'
import { useMapToolsStore } from '@/stores/map/map-tools.store'

export function useTransitLayersService() {
  const router = useRouter()

  // ============================================================================
  // TRANSIT STOP CLICK HANDLERS
  // ============================================================================

  /**
   * Add click handlers for transit stops to open place detail view
   */
  function addTransitStopClickHandlers(
    mapStrategy: MapStrategy,
    layerId: string,
  ) {
    if (!mapStrategy?.mapInstance) return

    const handleClick = (event: any) => {
      if (useMapToolsStore().rawClickCapture) return
      const feature = event.features?.[0]
      if (feature && feature.properties) {
        const onestopId =
          feature.properties.onestop_id || feature.properties.stop_id
        if (onestopId) {
          mapStrategy.dispatchPoiClick(event, () => {
            router.push({
              name: AppRoute.PLACE_PROVIDER,
              params: {
                provider: 'transitland',
                placeId: onestopId,
              },
            })
          })
        }
      }
    }

    const handleMouseEnter = () => {
      if (mapPoiClickPolicy.enabled && !useMapToolsStore().rawClickCapture) {
        mapStrategy.mapInstance.getCanvas().style.cursor = 'pointer'
      }
    }

    const handleMouseLeave = () => {
      if (!useMapToolsStore().rawClickCapture) {
        mapStrategy.mapInstance.getCanvas().style.cursor = ''
      }
    }

    // Add all handlers
    mapStrategy.mapInstance.on('click', layerId, handleClick)
    mapStrategy.mapInstance.on('mouseenter', layerId, handleMouseEnter)
    mapStrategy.mapInstance.on('mouseleave', layerId, handleMouseLeave)
  }

  // ============================================================================
  // BULK VISIBILITY OPERATIONS
  // ============================================================================

  return {
    addTransitStopClickHandlers,
  }
}
