import { computed, onUnmounted } from 'vue'
import { mapEventBus } from '@/lib/event-bus'
import { onOverlaysNeeded } from '@/services/map/map-overlay.service'
import { useHotkeys } from '@/composables/useHotkeys'
import { useMapToolsStore, type MapToolId } from '@/stores/map/map-tools.store'
import type { MapEvents } from '@/types/map.types'

type MapClick = MapEvents['click']

export interface MapToolOptions {
  id: Exclude<MapToolId, 'none'>
  /** Receives map clicks in place of the map's own handlers while captured. */
  onClick: (event: MapClick) => void
  /** Restores what a basemap swap or a change of engine wiped, while the tool is active. */
  onRedraw?: () => void
}

/** What every map tool shares: activity, click capture, Escape to close and redrawing. */
export function useMapTool({ id, onClick, onRedraw }: MapToolOptions) {
  const mapToolsStore = useMapToolsStore()
  const isActive = computed(() => mapToolsStore.activeTool === id)

  let clickHandler: ((event: MapClick) => void) | null = null

  function captureClicks() {
    if (clickHandler) return
    clickHandler = event => onClick(event)
    mapEventBus.setOverride('click', clickHandler)
  }

  function releaseClicks() {
    if (!clickHandler) return
    mapEventBus.removeOverride('click', clickHandler)
    clickHandler = null
  }

  function close() {
    mapToolsStore.setActiveTool('none')
  }

  useHotkeys([
    {
      key: ['escape'],
      handler: () => {
        if (isActive.value) close()
      },
      id: `${id}-close`,
      category: 'tools',
      name: `Close ${id} tool`,
      description: `Close the ${id} tool`,
    },
  ])

  const stopRedraw = onOverlaysNeeded(() => {
    if (isActive.value) onRedraw?.()
  })

  onUnmounted(() => {
    stopRedraw()
    releaseClicks()
  })

  return { isActive, close, captureClicks, releaseClicks }
}
