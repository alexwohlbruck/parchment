import { computed, watch, ref, toRaw } from 'vue'
import axios from 'axios'
import { storeToRefs } from 'pinia'
import { useRoute, useRouter } from 'vue-router'
import { api } from '@/lib/api'
import { createSharedComposable } from '@vueuse/core'
import { useGeolocationService } from '@/services/device/geolocation.service'
import { useOrientationService } from '@/services/device/orientation.service'
import { startMotion } from '@/lib/directions/start-motion'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { useNavigationPreferencesStore } from '@/stores/preferences/navigation-preferences.store'
import { TRIP_SORTS, type TripSort } from '@/lib/preferences/navigation-preferences'
import { Waypoint } from '@/types/map.types'
import { TripsResponse } from '@/types/directions.types'
import { LngLat } from 'maplibre-gl'
import type { Place } from '@/types/place.types'
import { useGeocodingService } from '@/services/search/geocoding.service'
import { getSearchResultName } from '@/lib/search/search-result'
import { useVehiclesStore } from '@/stores/vehicles.store'
import { usePlaceService } from '@/services/place/place.service'
import { mapCandidate } from '@/lib/directions/trip-response'
import type { TripCandidate } from '@server/types/trip.types'
import { withCuratedTripColors } from '@/services/transit/portolan/portolan-bullets.service'
import { isOffline } from '@/lib/connectivity'
import { getNetworkErrorKind, isRetriableNetworkError } from '@/lib/network-errors'
import { hasOfflineRegions, planOffline } from '@/services/offline/offline-engine.service'
import { OFFLINE_SOURCE_ID } from '@/lib/offline/offline-packages'
import {
  serializeDirectionsQuery,
  parseDirectionsQuery,
  directionsQueryEquals,
  startsHere,
  shareableWaypointId,
} from '@/lib/directions/directions-url'
import {
  CURRENT_LOCATION_ID,
  currentLocationWaypoint,
  hasUsableFix,
} from '@/lib/directions/current-location'
import {
  locatedVehicles,
  tripRequest,
  tripRequestKey,
} from '@/lib/directions/trip-request'
import { tripsResponse } from '@/lib/directions/trips-response'
import { excludedFor, fitsSelection } from '@/lib/directions/mode-selection'
import { createLegPlanner, type LegRequest } from '@/services/directions/leg-planner'
import { sharedLinkWaypoints } from '@/lib/directions/shared-link-waypoints'
import {
  LEAVE_NOW_CACHE_TTL_MS,
  PLAN_CACHE_TTL_MS,
  planCacheKey,
  readPlanCache,
  writePlanCache,
} from '@/services/directions/plan-cache'

const MIN_WAYPOINTS = 2

function directionsService() {
  const store = useDirectionsStore()
  const { waypoints, selectedMode, sortPreference, effectiveSort, departureTime, routingPreferences } = storeToRefs(store)
  const navigationPreferences = useNavigationPreferencesStore()
  /** The standing exclusions, adjusted for the modes picked for this search. */
  const excludedModes = computed(() => excludedFor(store.modeSelection, navigationPreferences.excludedModes))

  const lastRequestKey = ref('')
  // Tracks the in-flight directions request so a newer one can abort it.
  const abortController = ref<AbortController | null>(null)

  const {
    coords,
    isSupported: isGeolocationSupported,
    resume,
  } = useGeolocationService()
  const orientation = useOrientationService()

  function currentMotion() {
    return startMotion({
      course: coords.value.heading,
      speed: coords.value.speed,
      compass: orientation.heading.value,
      compassAccuracy: orientation.headingAccuracy.value,
    })
  }

  /** Active vehicles whose location the user is happy to route from. */
  function collectAvailableVehicles() {
    if (routingPreferences.value.useKnownVehicleLocations === false) return []
    return locatedVehicles(useVehiclesStore().activeVehicles)
  }

  function getRequestKey(wps: Waypoint[], mode: string, prefs: unknown): string {
    return tripRequestKey(wps, {
      mode: [mode, ...store.modeSelection].join('+'),
      sort: effectiveSort.value,
      excludedModes: excludedModes.value,
      departureTime: departureTime.value,
      preferences: prefs,
    })
  }

  function buildTripRequest(wps: Waypoint[], departAt = departureTime.value) {
    return tripRequest(wps, {
      selectedMode: selectedMode.value,
      sort: effectiveSort.value,
      excludedModes: excludedModes.value,
      availableVehicles: collectAvailableVehicles(),
      routingPreferences: routingPreferences.value,
      departureTime: departAt,
      originMotion: currentMotion(),
      requestId: `frontend-${Date.now()}-${Math.random().toString(36).substr(2, 9)}`,
    })
  }

  type PlanRequest = ReturnType<typeof buildTripRequest> & { heldVehicle?: LegRequest['heldVehicle'] }

  /**
   * The planner's answer for a request, from the plan cache when the same
   * inputs were planned recently in this tab (same trip ids and times, so a
   * refresh on a trip lands back on it), else online, else from saved areas.
   */
  async function fetchPlan(request: PlanRequest, wps: Waypoint[], signal: AbortSignal, { fresh = false } = {}) {
    const planKey = planCacheKey(request)
    const cached = fresh ? null : readPlanCache(planKey, request.preferredDepartureTime ? PLAN_CACHE_TTL_MS : LEAVE_NOW_CACHE_TTL_MS)
    if (cached) return withSelectedModes(cached)

    const data = isOffline.value
      ? await planFromSavedAreas(request)
      : await api
          .post('/directions/', request, { signal, timeout: 30_000 })
          .then(r => r.data)
          .catch(async error => {
            if (!isRetriableNetworkError(getNetworkErrorKind(error))) throw error
            return (await planFromSavedAreas(request)) ?? Promise.reject(error)
          })
    if (!data) throw new Error('No saved area covers this trip')

    const response = await toTripsResponse(data, wps, request)
    writePlanCache(planKey, response)
    return withSelectedModes(response)
  }

  /** Only the trips that use the modes picked for this search. */
  function withSelectedModes(response: TripsResponse): TripsResponse {
    const trips = response.trips.filter(trip => fitsSelection(store.modeSelection, trip.segments))
    return trips.length === response.trips.length ? response : { ...response, trips }
  }

  const legs = createLegPlanner({
    legKey: wps => getRequestKey(wps, selectedMode.value, routingPreferences.value),
    fetchLeg: ({ waypoints: pair, timing, heldVehicle }, signal, fresh) => {
      // The leg's timing already accounts for every stay and time set on its stops.
      const untimed = pair.map(wp => ({ ...wp, timeConstraint: null }))
      const request: PlanRequest = buildTripRequest(untimed, timing.departAt ?? null)
      if (timing.arriveBy) Object.assign(request.waypoints[1], { arriveBy: timing.arriveBy })
      if (heldVehicle !== undefined) request.heldVehicle = heldVehicle
      return fetchPlan(request, pair, signal, { fresh })
    },
  })

  /**
   * Fetch directions from API.
   *
   * Any in-flight request is aborted before a new one starts. When the user
   * tweaks waypoints/mode/sort while trips are still loading, the stale
   * request must not win the race — otherwise its late response overwrites
   * (or, worse, the early-return guard suppressed) the results for the
   * inputs the user actually wants.
   *
   * `quiet` re-plans the same search in place: no spinner, no plan cache, and
   * the shown results survive a failure.
   */
  async function getDirections({ quiet = false } = {}) {
    refreshCurrentLocation()
    const validWaypoints = waypoints.value.filter(wp => wp.lngLat)

    // Need at least 2 waypoints — drop any in-flight request and clear.
    if (validWaypoints.length < MIN_WAYPOINTS) {
      abortController.value?.abort()
      abortController.value = null
      legs.clear()
      store.unsetTrips()
      lastRequestKey.value = ''
      store.setLoading(false)
      return
    }

    if (validWaypoints.length > MIN_WAYPOINTS) {
      abortController.value?.abort()
      abortController.value = null
      lastRequestKey.value = ''
      legs.plan(validWaypoints, { fresh: quiet })
      return
    }
    if (store.legPlans.length) {
      legs.clear()
      store.unsetTrips()
    }

    const requestKey = getRequestKey(
      validWaypoints,
      selectedMode.value,
      routingPreferences.value,
    )

    // Identical to the request already in flight (or the last one resolved) —
    // nothing to do.
    if (!quiet && requestKey === lastRequestKey.value) return

    // Back from a trip's page: the list it left is still in the store. Show it
    // as is, and refresh it quietly once it's older than a leave-now plan lasts.
    if (!quiet && requestKey === store.plannedKey && store.trips) {
      lastRequestKey.value = requestKey
      if (!departureTime.value && Date.now() - store.plannedAt > LEAVE_NOW_CACHE_TTL_MS) void getDirections({ quiet: true })
      return
    }

    // Supersede any in-flight request: its inputs are now stale.
    abortController.value?.abort()
    const controller = new AbortController()
    abortController.value = controller

    lastRequestKey.value = requestKey
    if (!quiet) store.setLoading(true)

    try {
      const response = await fetchPlan(buildTripRequest(validWaypoints), validWaypoints, controller.signal, { fresh: quiet })
      store.setTrips(response, { keepSelection: quiet })
      store.setPlanned(requestKey)
      void nameCurrentLocationOrigin(response)
    } catch (error) {
      // Aborted by a newer request — leave all state to that request.
      if (axios.isCancel(error)) return
      console.error('Failed to fetch directions:', error)
      if (!quiet) store.unsetTrips()
      lastRequestKey.value = '' // Allow retry
    } finally {
      // Only the request that is still current may clear the shared loading
      // flag — an aborted predecessor must not switch off the spinner for
      // the request that replaced it.
      if (abortController.value === controller) {
        store.setLoading(false)
        abortController.value = null
      }
    }
  }

  /** Trips planned on the device from saved areas, or null when none covers the trip. */
  async function planFromSavedAreas(request: ReturnType<typeof buildTripRequest>) {
    if (!hasOfflineRegions()) return null
    const ends = [request.waypoints[0], request.waypoints.at(-1)!]
    const response = await planOffline({
      origin: ends[0].location,
      destination: ends[1].location,
      selectedMode: request.selectedMode,
      departAfter: request.preferredDepartureTime ? Date.parse(request.preferredDepartureTime) : Date.now(),
      requestId: request.requestId,
    })
    if (!response?.trips.length) return null
    return { ...response, request, metadata: { ...response.metadata, providers: [OFFLINE_SOURCE_ID] } }
  }

  /** The planner's answer for these waypoints, as the trips the panel lists. */
  async function toTripsResponse(
    data: any,
    validWaypoints: Waypoint[],
    request: ReturnType<typeof buildTripRequest>,
  ): Promise<TripsResponse> {
    return tripsResponse(
      data,
      validWaypoints,
      request.availableVehicles,
      await withCuratedTripColors(data.trips.map((c: TripCandidate, i: number) => mapCandidate(c, i, validWaypoints.map(wp => wp.place)))),
    )
  }

  /** Shows a plan made elsewhere (Ask) for the current waypoints, exactly as if Directions had planned it. */
  async function showPlan(data: any): Promise<TripsResponse> {
    const validWaypoints = waypoints.value.filter(wp => wp.lngLat)
    const request = buildTripRequest(validWaypoints)
    // Claim these inputs before awaiting, so the auto-plan watcher doesn't plan them again.
    abortController.value?.abort()
    lastRequestKey.value = getRequestKey(validWaypoints, selectedMode.value, routingPreferences.value)
    const response = await toTripsResponse(data, validWaypoints, request)
    store.setTrips(response)
    store.setPlanned(lastRequestKey.value)
    writePlanCache(planCacheKey(request), response)
    return response
  }

  /**
   * Names the point a current-location trip sets out from. "Current location"
   * follows the traveller; the trip's origin is where they stood when it was planned.
   */
  async function nameCurrentLocationOrigin(response: TripsResponse) {
    const origin = response.request.waypoints[0]
    if (origin?.place?.id !== CURRENT_LOCATION_ID) return
    const { lat, lng } = origin.coordinate
    const geocoded = await useGeocodingService()
      .reverseGeocode({ lat, lng, limit: 1 })
      .catch(() => null)
    const found = geocoded?.results[0]
    const planned = store.trips?.request
    if (!found || !planned || toRaw(planned) !== response.request) return
    const name = getSearchResultName(found)
    if (!name) return
    const entry = planned.waypoints[0]
    entry.name = name
    entry.place = { ...entry.place!, name: { value: name, sourceId: found.name?.sourceId ?? '' } }
  }

  /** Moves current-location waypoints to the latest fix. */
  function refreshCurrentLocation() {
    const fresh = getCurrentLocationWaypoint()?.lngLat
    if (!fresh) return
    waypoints.value.forEach((wp, index) => {
      if (wp.place?.id !== CURRENT_LOCATION_ID || !wp.lngLat) return
      if (wp.lngLat.lat === fresh.lat && wp.lngLat.lng === fresh.lng) return
      store.setWaypoint(index, getCurrentLocationWaypoint()!)
    })
  }

  /**
   * Fill in everything a waypoint's place record is missing.
   *
   * A waypoint arrives holding whatever the surface that set it happened to
   * know: an autocomplete row carries a name, coordinates and an icon; a
   * shared link carries a name and an id. The trip timeline and the map
   * markers render from that record, so a thin one shows a grey pin and a
   * bare name where the place has a category, hours and a rating. Look the
   * full record up in the background and swap it in — the place cache makes
   * a repeat lookup free.
   */
  /**
   * Ids already looked up. A waypoint's record is replaced by the lookup's
   * result, which triggers the watcher again — and the surfaces that set
   * waypoints do so on every keystroke-driven selection, so without this the
   * same place would be fetched over and over.
   */
  const hydratedPlaceIds = new Set<string>()

  async function hydrateWaypointPlace(index: number, placeId: string) {
    const { lookupPlaceById } = usePlaceService()
    const full = await lookupPlaceById(placeId)
    if (!full) return

    const current = waypoints.value[index]
    // The waypoint may have moved on while the lookup was in flight.
    if (current?.place?.id !== placeId) return

    // The waypoint's own coordinates win: the user picked that point, and a
    // POI's canonical centre can sit metres away from it.
    store.setWaypoint(index, { ...current, place: full })
  }

  /**
   * Helper function to set a waypoint and reverse geocode if needed
   * This ensures consistent behavior across all waypoint-setting functions
   */
  async function setWaypointWithGeocoding(index: number, waypoint: Waypoint) {
    // Immediately set the waypoint with coordinates (for instant feedback)
    store.setWaypoint(index, waypoint)
    
    // If waypoint has coordinates but no place info (e.g., from map click),
    // try to reverse geocode to get address information in the background
    if (waypoint.lngLat && !waypoint.place) {
      // Reverse geocode in the background
      const geocodingService = useGeocodingService()
      geocodingService.reverseGeocode({
        lat: waypoint.lngLat.lat,
        lng: waypoint.lngLat.lng,
        limit: 1,
      }).then(result => {
        // If we got a result, update the waypoint with place info
        if (result.results && result.results.length > 0) {
          const place = result.results[0]

          // Update the waypoint with the geocoded place info
          const updatedWaypoint = {
            ...waypoints.value[index],
            place: place,
          }
          store.setWaypoint(index, updatedWaypoint)
        }
      }).catch(error => {
        console.error('[Directions] Failed to reverse geocode waypoint:', error)
        // Continue without place info if geocoding fails
      })
    }
  }

  // Waypoint management
  async function fillWaypoint(waypoint: Waypoint) {
    const emptyIndex = waypoints.value.findIndex(wp => !wp.lngLat)
    const targetIndex = emptyIndex !== -1 ? emptyIndex : waypoints.value.length
    await setWaypointWithGeocoding(targetIndex, waypoint)
  }

  function setWaypoint(index: number, waypoint: Waypoint) {
    store.setWaypoint(index, waypoint)
  }

  /**
   * Move an existing waypoint to a new location (e.g. from dragging its
   * marker on the map). Clears prior place info so we reverse-geocode the new
   * coordinates. Safe to call with an out-of-range index — it's a no-op.
   */
  async function moveWaypoint(
    index: number,
    lngLat: { lng: number; lat: number },
  ) {
    if (index < 0 || index >= waypoints.value.length) return
    await setWaypointWithGeocoding(index, {
      lngLat: new LngLat(lngLat.lng, lngLat.lat),
      place: null,
    })
  }

  function setWaypoints(wps: Waypoint[]) {
    store.setWaypoints(wps)
  }

  function clearWaypoints() {
    store.setWaypoints([{ lngLat: null }, { lngLat: null }] as Waypoint[])
  }

  /** Drops the planned trip and its waypoints, and with them everything they draw on the map. */
  function clearTrip() {
    clearWaypoints()
    legs.clear()
    store.unsetTrips()
  }

  function removeWaypoint(index: number) {
    if (waypoints.value.length <= MIN_WAYPOINTS) {
      store.setWaypoint(index, { ...waypoints.value[index], lngLat: null })
    } else {
      store.removeWaypoint(index)
    }
  }

  function addWaypoint(waypoint?: Waypoint) {
    store.setWaypoint(waypoints.value.length, waypoint || { lngLat: null })
  }

  async function directionsFrom(waypoint: Waypoint) {
    await setWaypointWithGeocoding(0, waypoint)
  }

  /**
   * Get current location as a waypoint
   * Returns null if geolocation is not supported or not available
   */
  function getCurrentLocationWaypoint(): Waypoint | null {
    if (
      !isGeolocationSupported.value || !hasUsableFix(coords.value)
    ) {
      return null
    }
    return currentLocationWaypoint(coords.value.latitude, coords.value.longitude)
  }

  /**
   * Populate the origin (first waypoint) with current location
   * This is useful when clicking "Directions" buttons to automatically set the starting point
   */
  function populateOriginWithCurrentLocation() {
    const currentLocation = getCurrentLocationWaypoint()
    if (currentLocation) {
      store.setWaypoint(0, currentLocation)
    }
  }

  /**
   * Set up directions with current location as origin and destination waypoint
   * Only populates the first waypoint with current location if it's empty
   */
  async function directionsTo(waypoint: Waypoint) {
    // Only populate origin if it's empty
    if (!waypoints.value[0]?.lngLat) {
      populateOriginWithCurrentLocation()
    }
    await setWaypointWithGeocoding(1, waypoint)
  }

  // Every surface that sets a waypoint — the picker, a map click, a shared
  // link, the place page's Directions button — routes through the store, so
  // hydration hangs off the store rather than off each of them remembering to
  // ask for it.
  watch(
    waypoints,
    wps => {
      wps.forEach((wp, index) => {
        const id = wp.place?.id
        if (!id || hydratedPlaceIds.has(id)) return
        hydratedPlaceIds.add(id)
        hydrateWaypointPlace(index, id)
      })
    },
    { deep: true, immediate: true },
  )

  /**
   * Keep the planned trip's stops pointing at the places the store now holds.
   *
   * A plan echoes back the waypoints it was built from, but a waypoint's place
   * record keeps improving after the fact — reverse geocoding a dropped pin,
   * looking up a stop restored from a link, filling in a thin autocomplete
   * row. Whether that lands before the plan, during it, or against a cached
   * plan restored whole, the trip has to end up rendering the record the user
   * would see anywhere else, without re-planning the route to get it.
   */
  watch(
    [waypoints, () => store.trips],
    () => {
      const planned = store.trips?.request?.waypoints
      if (!planned) return
      const settled = waypoints.value.filter(wp => wp.lngLat)
      planned.forEach((entry, i) => {
        const place = settled[i]?.place
        // A current-location stop keeps the name it was planned under.
        if (!place || entry.place === place || place.id === CURRENT_LOCATION_ID) return
        entry.place = place
        entry.name = getSearchResultName(place as Place)
      })
    },
    { deep: true, immediate: true },
  )

  // Directions inputs live in the query string (?wp=lat,lng,label&mode=…)
  // so links can be bookmarked, shared, and reproduced exactly.
  const route = useRoute()
  const router = useRouter()

  /** Hydrate the store from a shared/bookmarked directions URL. */
  function applyUrlState(): boolean {
    const state = parseDirectionsQuery(route.query)
    if (!state) return false

    const wps = sharedLinkWaypoints(state.waypoints)
    const fromHere = startsHere(route.query)
    if (fromHere) wps.unshift(getCurrentLocationWaypoint() ?? ({ lngLat: null } as Waypoint))
    while (wps.length < MIN_WAYPOINTS) wps.push({ lngLat: null } as Waypoint)

    if (state.mode) store.selectedMode = state.mode as typeof selectedMode.value
    if (TRIP_SORTS.includes(state.sort as TripSort)) store.sortPreference = state.sort as TripSort
    if (state.depart) store.departureTime = state.depart
    store.setWaypoints(wps)
    if (fromHere && !wps[0].lngLat) fillOriginOnFirstFix()
    return true
  }

  /** A link that starts from here, opened before the first fix: From fills in once one arrives, unless it's been set. */
  function fillOriginOnFirstFix() {
    const stop = watch(coords, () => {
      const here = getCurrentLocationWaypoint()
      if (!here) return
      stop()
      if (!waypoints.value[0]?.lngLat) store.setWaypoint(0, here)
    })
  }

  /** Reflect the current inputs into the URL (replace — no history spam). */
  function syncUrl() {
    if (!route.path.startsWith('/directions')) return
    const q = serializeDirectionsQuery({
      waypoints: waypoints.value
        .filter((w) => w.lngLat)
        .map((w) => ({
          lat: w.lngLat!.lat,
          lng: w.lngLat!.lng,
          label: (w.place ? getSearchResultName(w.place as Place) : '') || undefined,
          id: shareableWaypointId(w.place),
        })),
      mode: selectedMode.value,
      sort: sortPreference.value || undefined,
      depart: departureTime.value || undefined,
    })
    if (directionsQueryEquals(q, route.query)) return
    const { wp: _wp, wpid: _wpid, mode: _mode, sort: _sort, depart: _depart, ...rest } = route.query
    router.replace({ query: { ...rest, ...q } }).catch(() => {})
  }

  applyUrlState()
  watch([waypoints, selectedMode, sortPreference, departureTime], syncUrl, {
    deep: true,
  })

  // Auto-fetch when waypoints, mode, preferences, sort, or departure time
  // change. `immediate` matters: applyUrlState() above hydrates the store
  // BEFORE this watcher registers, so a page refresh with URL params would
  // otherwise restore the inputs without ever planning — watchers don't
  // see mutations that precede them. The immediate run plans from the
  // hydrated state (and no-ops harmlessly when fewer than 2 waypoints).
  watch(
    [waypoints, selectedMode, effectiveSort, excludedModes, departureTime, routingPreferences, () => store.leavingNow],
    () => getDirections(),
    { deep: true, immediate: true },
  )

  // Request geolocation permissions early so current location is available
  if (isGeolocationSupported.value) {
    resume()
  }

  return {
    getDirections,
    showPlan,
    collectAvailableVehicles,
    replan: () => getDirections({ quiet: true }),
    chooseLegOption: legs.choose,
    leaveNow: legs.leaveNow,
    refreshCurrentLocation,
    fillWaypoint,
    setWaypoint,
    setWaypoints,
    clearWaypoints,
    clearTrip,
    removeWaypoint,
    addWaypoint,
    moveWaypoint,
    directionsFrom,
    directionsTo,
    getCurrentLocationWaypoint,
    currentLocationWaypoint,
    populateOriginWithCurrentLocation,
  }
}

export const useDirectionsService = createSharedComposable(directionsService)
