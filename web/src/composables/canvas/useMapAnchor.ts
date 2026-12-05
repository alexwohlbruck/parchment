/**
 * A screen point that follows a place on the map, for HTML laid over it —
 * a feature's popup, or the text box a note is typed into.
 */

import {
  computed,
  onScopeDispose,
  shallowRef,
  toValue,
  watch,
  type MaybeRefOrGetter,
} from 'vue'
import { useElementBounding } from '@vueuse/core'
import type { Position } from 'geojson'
import { useMapService } from '@/services/map/map.service'
import { mapEventBus } from '@/lib/event-bus'
import { useAppStore } from '@/stores/app.store'
import { toContainerRect } from '@/lib/map/camera/map-padding'

export function useMapAnchor(position: MaybeRefOrGetter<Position | null>) {
  const mapService = useMapService()

  /** The element to teleport into; points are measured from its corner. */
  const container = computed(() =>
    mapService.isMapReady.value ? mapService.getContainer() : null,
  )
  const bounds = useElementBounding(container)
  const appStore = useAppStore()

  /** The part of the map no sheet or panel covers, in container pixels. */
  const visible = computed(() =>
    toContainerRect(appStore.visibleMapArea, {
      left: bounds.left.value,
      top: bounds.top.value,
    }),
  )

  const point = shallowRef<{ x: number; y: number } | null>(null)

  function reproject() {
    const at = toValue(position)
    point.value = at ? mapService.project({ lng: at[0], lat: at[1] } as never) : null
  }

  watch([() => toValue(position), container], reproject, { immediate: true })
  mapEventBus.on('move', reproject)
  onScopeDispose(() => mapEventBus.off('move', reproject))

  return {
    container,
    point,
    visible,
  }
}
