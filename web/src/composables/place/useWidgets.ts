import { OFFLINE_SOURCE_ID } from '@/lib/offline/offline-packages'
import { shallowRef, triggerRef, watch, onUnmounted, type Ref } from 'vue'
import axios from 'axios'
import { useRoute } from 'vue-router'
import { fetchWidget as fetchPlaceWidget } from '@/services/place/place-widgets.service'
import type { Place, WidgetDescriptor, WidgetResponse } from '@/types/place.types'
import { WidgetDataType, WidgetType } from '@/types/place.types'
import { isOffline } from '@/lib/connectivity'
import { offlineDepartures } from '@/services/offline/offline-engine.service'

export interface WidgetState {
  loading: boolean
  data: WidgetResponse | null
  error: string | null
}

/**
 * Unique key for a widget descriptor.
 * Uses type + strategy param (if present) so multiple related_places widgets
 * (children / parent / admin) can coexist in the same map.
 */
export function descriptorKey(desc: WidgetDescriptor): string {
  const strategy = (desc.params as Record<string, string>)?.strategy
  return strategy ? `${desc.type}:${strategy}` : desc.type
}

export function useWidgets(place: Ref<Partial<Place> | null>) {
  const route = useRoute()

  /**
   * Params the URL adds on top of the descriptor's own.
   *
   * `complex` comes from tapping a merged station label on the map — one
   * symbol drawn over a whole interchange — and asks the transit widget for
   * every station in it rather than the one the coordinates landed on. The
   * descriptor is built server-side from the place alone and cannot know
   * which symbol was tapped, so it rides the route instead.
   */
  const urlParams = (): Record<string, string> =>
    route.query.complex ? { complex: '1' } : {}
  // shallowRef: Map mutations (.set/.delete) don't trigger Vue reactivity on their own.
  // We call triggerRef(widgetStates) after every mutation instead of replacing the Map.
  const widgetStates = shallowRef<Map<string, WidgetState>>(new Map())

  // Each time the place changes, the previous widgets' requests are aborted.
  // onUnmounted also aborts anything still in flight when the component tears down.
  let controller = new AbortController()
  onUnmounted(() => controller.abort())

  watch(
    // The URL's own params are part of the request, so a change to them has to
    // refetch even when the place has not moved.
    [() => place.value?.widgets, () => route.query.complex],
    async ([widgets]) => {
      // Abort any in-flight widget requests from the previous place
      controller.abort()
      controller = new AbortController()
      const signal = controller.signal

      // Clear stale widget states
      widgetStates.value = new Map()

      if (!widgets?.length) return

      // Resolve static widgets immediately; initialise async widgets as loading
      for (const descriptor of widgets) {
        const key = descriptorKey(descriptor)

        if (descriptor.dataType === WidgetDataType.STATIC) {
          // Data is embedded in the descriptor — parse and set immediately (no skeleton)
          const raw = (descriptor.params as Record<string, string>).staticData
          const data: WidgetResponse | null = raw ? JSON.parse(raw) : null
          widgetStates.value.set(key, { loading: false, data, error: null })
        } else {
          // ASYNC widget — show skeleton while fetching
          widgetStates.value.set(key, { loading: true, data: null, error: null })
        }
      }
      triggerRef(widgetStates)

      // Fetch all async widgets in parallel
      const asyncWidgets = widgets.filter(d => d.dataType === WidgetDataType.ASYNC)
      await Promise.allSettled(asyncWidgets.map(desc => fetchWidget(desc, signal)))
    },
    { immediate: true },
  )

  /** Scheduled departures from a saved area's timetable, for a stop opened with no connection. */
  async function offlineWidget(descriptor: WidgetDescriptor): Promise<WidgetResponse | null> {
    if (descriptor.type !== WidgetType.TRANSIT) return null
    const p = descriptor.params as Record<string, string | number | undefined>
    const board = await offlineDepartures({
      feedId: p.feedId ? String(p.feedId) : undefined,
      stopId: p.stopId ? String(p.stopId) : undefined,
      lat: p.lat !== undefined ? Number(p.lat) : undefined,
      lng: p.lng !== undefined ? Number(p.lng) : undefined,
    }).catch(() => null)
    return board ? { type: WidgetType.TRANSIT, data: { value: board, sourceId: OFFLINE_SOURCE_ID }, sources: [] } : null
  }

  async function fetchWidget(descriptor: WidgetDescriptor, signal: AbortSignal) {
    const key = descriptorKey(descriptor)
    const offline = isOffline.value ? await offlineWidget(descriptor) : null
    if (offline) {
      widgetStates.value.set(key, { loading: false, data: offline, error: null })
      triggerRef(widgetStates)
      return
    }
    try {
      const data = await fetchPlaceWidget(
        descriptor.type,
        { ...descriptor.params, ...urlParams() },
        signal,
      )

      widgetStates.value.set(key, {
        loading: false,
        data,
        error: null,
      })
    } catch (e) {
      if (axios.isCancel(e)) return // silently discard — component navigated away
      widgetStates.value.set(key, {
        loading: false,
        data: null,
        error: e instanceof Error ? e.message : 'Failed to load widget',
      })
    }
    triggerRef(widgetStates)
  }

  function getWidgetState(key: string): WidgetState | undefined {
    return widgetStates.value.get(key)
  }

  return { widgetStates, getWidgetState, descriptorKey }
}
