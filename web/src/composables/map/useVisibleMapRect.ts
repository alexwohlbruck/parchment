import { computed } from 'vue'
import { useElementBounding } from '@vueuse/core'
import { useMapService } from '@/services/map/map.service'
import { useAppStore } from '@/stores/app.store'
import { toContainerRect } from '@/lib/map/camera/map-padding'
import { intersectRect } from '@/lib/map-marker'

/** The unobstructed part of the map, in map container pixels. */
export function useVisibleMapRect() {
  const mapService = useMapService()
  const appStore = useAppStore()

  const container = computed(() =>
    mapService.isMapReady.value ? mapService.getContainer() : null,
  )
  const bounds = useElementBounding(container)

  const rect = computed(() => {
    const { left, top, width, height } = bounds
    const area = toContainerRect(appStore.visibleMapArea, { left: left.value, top: top.value })
    // The drawer's obstruction includes its button column, which only covers the map's top corner.
    const overhang = Math.min(appStore.leftSheetButtonColumnWidth, Math.max(0, area.x))
    return intersectRect(
      { ...area, x: area.x - overhang, width: area.width + overhang },
      { x: 0, y: 0, width: width.value, height: height.value },
    )
  })

  return { container, rect }
}
