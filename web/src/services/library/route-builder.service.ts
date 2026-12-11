import { ref, watch } from 'vue'
import axios from 'axios'
import { storeToRefs } from 'pinia'
import { LngLat } from 'maplibre-gl'
import { createSharedComposable } from '@vueuse/core'
import { useRouteBuilderStore } from '@/stores/library/route-builder.store'
import { useRoutesService } from '@/services/library/routes.service'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { useGeocodingService } from '@/services/search/geocoding.service'
import { getSearchResultName } from '@/lib/search/search-result'
import { translate as t } from '@/lib/i18n'
import type { Place } from '@/types/place.types'
import {
  backendMode,
  RouteSnapAborted,
  routeWaypointsToPath,
} from '@/services/directions/route-snapping.service'
import { preferencesFor, routingPreferencesFor } from '@/lib/library/route-preferences'
import type {
  RouteBody,
  RouteScheme,
} from '@/types/routes.types'

function routeBuilderService() {
  const store = useRouteBuilderStore()
  const { waypoints, mode, preferences, isActive } = storeToRefs(store)
  const routesService = useRoutesService()
  const geocodingService = useGeocodingService()

  const abortController = ref<AbortController | null>(null)
  const lastKey = ref('')

  function routeKey(): string {
    return [
      mode.value,
      JSON.stringify(routingPreferencesFor(mode.value, preferences.value)),
      waypoints.value
        .map((w) => `${w.lat.toFixed(6)},${w.lng.toFixed(6)}${w.pathMode === 'straight' ? '~' : ''}`)
        .join(';'),
    ].join('|')
  }

  /**
   * Snap the dropped waypoints into a routed path via the directions engine.
   * Supersedes any in-flight request so the latest edit always wins.
   */
  async function connectDots() {
    if (!isActive.value) return
    const wps = waypoints.value
    if (wps.length < 2) {
      abortController.value?.abort()
      abortController.value = null
      store.clearRouted()
      store.isRouting = false
      lastKey.value = ''
      return
    }

    const key = routeKey()
    if (key === lastKey.value) return
    lastKey.value = key

    abortController.value?.abort()
    const controller = new AbortController()
    abortController.value = controller
    store.isRouting = true
    store.routeError = null

    try {
      const path = await routeWaypointsToPath({
        waypoints: wps.map(({ lat, lng, name, pathMode }) => ({ lat, lng, name, pathMode })),
        mode: mode.value,
        routingPreferences: routingPreferencesFor(mode.value, preferences.value),
        signal: controller.signal,
      })

      if (!path) {
        // Keep the last good geometry — a transient engine miss shouldn't
        // erase the route the user just built. Surface a soft error only.
        store.routeError = t('library.routeBuilder.errors.noRoute')
        return
      }

      store.setRouted({
        geometry: path.geometry,
        elevation: path.elevation,
        segments: path.segments,
        stats: path.stats,
      })
    } catch (error) {
      if (error instanceof RouteSnapAborted || axios.isCancel(error)) return
      console.error('[RouteBuilder] failed to connect waypoints:', error)
      // Preserve the last good geometry; surface a soft, retryable error.
      store.routeError = t('library.routeBuilder.errors.failed')
      lastKey.value = '' // allow the next change to retry from scratch
    } finally {
      if (abortController.value === controller) {
        store.isRouting = false
        abortController.value = null
      }
    }
  }

  /** Add a waypoint at a map location and reverse-geocode its label. */
  function addWaypointAt(lngLat: { lng: number; lat: number }) {
    store.addWaypoint({ lat: lngLat.lat, lng: lngLat.lng })
    void reverseGeocodeInto(store.waypoints.length - 1)
  }

  /** Add a via-point at `index` and reverse-geocode its label. */
  function insertWaypointAt(index: number, lngLat: { lng: number; lat: number }) {
    store.insertWaypoint(index, { lat: lngLat.lat, lng: lngLat.lng })
    void reverseGeocodeInto(index)
  }

  /** Move an existing waypoint (e.g. marker drag) and refresh its label. */
  function moveWaypointTo(index: number, lngLat: { lng: number; lat: number }) {
    store.moveWaypoint(index, { lat: lngLat.lat, lng: lngLat.lng })
    void reverseGeocodeInto(index)
  }

  async function reverseGeocodeInto(index: number) {
    const wp = store.waypoints[index]
    if (!wp) return
    try {
      const result = await geocodingService.reverseGeocode({
        lat: wp.lat,
        lng: wp.lng,
        limit: 1,
      })
      const place = result.results?.[0]
      const current = store.waypoints[index]
      // The point may have moved/been removed while we awaited — re-check.
      if (place && current && current.lat === wp.lat && current.lng === wp.lng) {
        current.name = getSearchResultName(place as Place)
      }
    } catch {
      // label is optional — leave it blank
    }
  }

  /** Build the persisted body from current builder state. */
  function buildBody(): RouteBody {
    return {
      waypoints: store.waypoints.map((w) => ({ ...w })),
      geometry: store.geometry,
      elevation: store.elevation.length ? store.elevation : undefined,
      segments: store.segments,
      pathMode: store.waypoints.slice(1).every((w) => w.pathMode === 'straight') ? 'straight' : 'snap',
      preferences: preferencesFor(store.mode, store.preferences),
      stats: store.stats ?? undefined,
    }
  }

  /** Save the current build as a new route (or update the edited one). */
  async function save(meta: {
    name: string
    description?: string
    icon?: string
    iconColor?: string
    scheme?: RouteScheme
  }) {
    const body = buildBody()
    if (store.editingRouteId) {
      return await routesService.updateRoute(store.editingRouteId, {
        name: meta.name,
        description: meta.description,
        icon: meta.icon,
        iconColor: meta.iconColor,
        mode: store.mode,
        body,
      })
    }
    return await routesService.createRoute({
      name: meta.name,
      description: meta.description,
      icon: meta.icon,
      iconColor: meta.iconColor,
      mode: store.mode,
      scheme: meta.scheme ?? store.scheme,
      body,
    })
  }

  /**
   * Push the current route into the directions flow as via-waypoints. Lets a
   * built/saved route be turned into live directions (and, later, guided
   * navigation). Returns true if there was something to hand off.
   */
  function toDirections(): boolean {
    if (store.waypoints.length < 2) return false
    const directionsStore = useDirectionsStore()
    directionsStore.setWaypoints(
      store.waypoints.map((w) => ({
        lngLat: new LngLat(w.lng, w.lat),
        place: w.name
          ? ({
              id: `route-wp`,
              name: { value: w.name },
              geometry: {
                value: { type: 'point', center: { lat: w.lat, lng: w.lng } },
              },
              externalIds: {},
              address: null,
              placeType: { value: 'route_waypoint' },
            } as unknown as Place)
          : null,
      })),
    )
    directionsStore.selectedMode = backendMode(store.mode) as any
    return true
  }

  // Re-route whenever the waypoints or mode change while building.
  watch([routeKey, isActive], connectDots)

  return {
    connectDots,
    addWaypointAt,
    insertWaypointAt,
    moveWaypointTo,
    buildBody,
    save,
    toDirections,
  }
}

export const useRouteBuilderService = createSharedComposable(routeBuilderService)
