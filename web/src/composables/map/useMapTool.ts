import { computed, onUnmounted } from 'vue'
import { mapEventBus } from '@/lib/event-bus'
import { useHotkeys } from '@/composables/useHotkeys'
import { useMapToolsStore, type MapToolId } from '@/stores/map/map-tools.store'
import type { MapEvents } from '@/types/map.types'

type MapClick = MapEvents['click']

export interface MapToolOptions {
  id: Exclude<MapToolId, 'none'>
  /** Receives map clicks in place of the map's own handlers while captured. */
  onClick: (event: MapClick) => void
  /** Restores what a basemap swap wiped, while the tool is active. */
  onStyleLoad?: () => void
}

/** What every map tool shares: activity, click capture, Escape to close and style reloads. */
export function useMapTool({ id, onClick, onStyleLoad }: MapToolOptions) {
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

  function handleStyleLoad() {
    if (isActive.value) onStyleLoad?.()
  }

  mapEventBus.on('style.load', handleStyleLoad)

  onUnmounted(() => {
    mapEventBus.off('style.load', handleStyleLoad)
    releaseClicks()
  })

  return { isActive, close, captureClicks, releaseClicks }
}
