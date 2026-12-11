import { computed, onScopeDispose, ref, shallowRef, watch, type Ref } from 'vue'
import { useEventListener } from '@vueuse/core'
import { storeToRefs } from 'pinia'
import { mapEventBus } from '@/lib/event-bus'
import { useMapService } from '@/services/map/map.service'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { useVisibleMapRect } from '@/composables/map/useVisibleMapRect'
import { measureThresholds, type MeasureClick } from '@/lib/measure/measure'
import {
  placementModeFor,
  readPointerMedia,
  type PlacementMode,
} from '@/lib/map/interaction/placement-mode'

/**
 * The fixed crosshair a touch-placed point aims with: the centre of the
 * unobstructed map, as a point and the coordinate under it. `placementMode`
 * follows each pointer that touches the map while active.
 */
export function useMapCrosshair(isActive: Ref<boolean>, placementMode: Ref<PlacementMode>) {
  const mapService = useMapService()
  const { container, rect } = useVisibleMapRect()

  const enabled = computed(() => isActive.value && placementMode.value === 'crosshair')
  const thresholds = computed(() => measureThresholds(placementMode.value))

  const point = computed(() => ({
    x: rect.value.x + rect.value.width / 2,
    y: rect.value.y + rect.value.height / 2,
  }))

  const target = shallowRef<MeasureClick | null>(null)
  function update() {
    const lngLat = enabled.value ? mapService.unproject(point.value) : null
    target.value = lngLat ? { lngLat, point: point.value } : null
  }

  watch([enabled, point], update, { immediate: true })
  watch(enabled, on => (on ? mapEventBus.on('move', update) : mapEventBus.off('move', update)), {
    immediate: true,
  })
  onScopeDispose(() => mapEventBus.off('move', update))

  useEventListener(container, 'pointerdown', (event: PointerEvent) => {
    if (!isActive.value || !event.pointerType) return
    placementMode.value = placementModeFor(event.pointerType, readPointerMedia())
  }, { capture: true })

  return { enabled, target, thresholds, container, placementMode }
}

/** The map tools' crosshair, whose mode is set by the input that opened the tool. */
export function useMapToolCrosshair(isActive: Ref<boolean>) {
  return useMapCrosshair(isActive, storeToRefs(useMapToolsStore()).placementMode)
}

/** A surface's own crosshair, starting from what the device's primary pointer suggests. */
export function usePlacementCrosshair(isActive: Ref<boolean>) {
  return useMapCrosshair(isActive, ref(placementModeFor(null, readPointerMedia())))
}
