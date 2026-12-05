<script setup lang="ts">
import { onMounted, onUnmounted, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useMapService } from '@/services/map/map.service'
import { MarkerIds } from '@/types/map.types'
import { LngLat } from 'maplibre-gl'
import { PLACE_AREA_ZOOM, PLACE_POINT_ZOOM } from '@/lib/place/place-camera'
import { usePlaceService } from '@/services/place/place.service'
import type { Place } from '@/types/place.types'
import { useAbortController } from '@/composables/useAbortController'
import { useConnectivity } from '@/composables/useConnectivity'
import PlacePanel from '@/components/place/PlacePanel.vue'
import OffscreenMarkerHint from '@/components/map/markers/OffscreenMarkerHint.vue'
import { AppRoute } from '@/router/app-route'
import { useRecentsStore } from '@/stores/recents.store'

type PlaceGeometry = NonNullable<Place['geometry']>['value']

const route = useRoute()
const router = useRouter()
const { currentPlace, loading, fetchPlaceDetails, fetchPlaceDetailsByName, fetchPlaceDetailsByCoordinates, setPartialPlace, seedPlaceFromLocal, seedPlaceFromOffline } =
  usePlaceService()
const { flyTo, fitBounds, addMarker, removeMarker, updatePlacePolygon } = useMapService()
const { nextSignal } = useAbortController()
const { isOffline, onReconnected } = useConnectivity()
const markerLngLat = shallowRef<LngLat | null>(null)
const recentsStore = useRecentsStore()

/** The page shows only what the device held, so reconnecting should load the rest. */
const shownOffline = shallowRef(false)

/**
 * Shows what the device knows about the place straight away, then keeps it
 * if the details fetch fails, so a saved, recent or coordinate place still
 * opens offline. The fetch's own failure path clears `currentPlace`.
 */
async function loadWithLocalFallback(
  placeId: string,
  fetchDetails: () => Promise<unknown>,
) {
  // Offline, a saved area's row beats the bare result a search tap leaves behind.
  const local = seedPlaceFromLocal(placeId)
  const seeded = (isOffline.value ? await seedPlaceFromOffline(placeId, local) : null) ?? local
  if (seeded) handlePlaceResult(seeded)
  // A fetch with no connection only answers from the cache, which may hold less than the seed.
  shownOffline.value = !!seeded && isOffline.value
  if (shownOffline.value) return
  const place = await fetchDetails()
  if (!place && seeded) currentPlace.value = seeded
  // Re-frame only for new data; the seeded place is already on the map.
  if (currentPlace.value !== seeded) handlePlaceResult(currentPlace.value)
}

async function loadPlace() {
  // Don't clear place - keep partial data visible during loading
  // clearPlace() // REMOVED
  
  // Clear any existing polygon
  updatePlacePolygon(null)

  const { type, id, provider, placeId, name, lat, lng } = route.params

  // Handle URL correction for nested routes
  // If we receive route parameters in incorrect positions, redirect to the correct route
  if (
    route.path.startsWith('/place/provider') ||
    route.path.startsWith('/place/location')
  ) {
    // Already in the correct route format
  } else if (
    provider === 'provider' &&
    typeof placeId === 'string' &&
    typeof id === 'string'
  ) {
    // Redirect to proper provider route
    router.replace({
      name: AppRoute.PLACE_PROVIDER,
      params: { provider: id, placeId },
    })
    return
  } else if (
    type === 'location' &&
    typeof id === 'string' &&
    typeof lat === 'string' &&
    typeof lng === 'string'
  ) {
    // Redirect to proper location route
    router.replace({
      name: AppRoute.PLACE_LOCATION,
      params: { name: id, lat, lng },
    })
    return
  }

  // Case 1: Legacy OSM route using type/id
  if (
    typeof type === 'string' &&
    typeof id === 'string' &&
    !['provider', 'location'].includes(type)
  ) {
    await loadWithLocalFallback(`osm/${type}/${id}`, () =>
      fetchPlaceDetails(`${type}/${id}`, 'osm', undefined, nextSignal()),
    )
    return
  }

  // Case 2: Provider-specific ID
  if (typeof provider === 'string' && typeof placeId === 'string') {
    // Pelias geocoder addresses (provider "pelias", placeId = the gid): seed the
    // panel from the cached search result so it paints instantly when navigated
    // from search, then resolve/enrich by gid via the backend (which also covers
    // the command palette and cold/shared URLs, where there's no cached result).
    if (provider === 'pelias') {
      setPartialPlace({ id: `pelias/${placeId}` })
      const partial = currentPlace.value
      const place = await fetchPlaceDetails(placeId, provider, undefined, nextSignal())
      if (!place && partial) currentPlace.value = partial
      handlePlaceResult(currentPlace.value)
      return
    }
    await loadWithLocalFallback(`${provider}/${placeId}`, () =>
      fetchPlaceDetails(placeId, provider, undefined, nextSignal()),
    )
    return
  }

  // Case 3: Name + location lookup (legacy /place/location/:name/:lat/:lng format)
  if (typeof name === 'string' && typeof lat === 'string' && typeof lng === 'string') {
    const coordinates = {
      lat: parseFloat(lat),
      lng: parseFloat(lng),
    }

    // Immediately add marker and move camera for partial place data
    if (currentPlace.value?.geometry?.value?.center) {
      handlePlaceResult(currentPlace.value)
    }

    // Use name-based search for more accurate results
    const place = await fetchPlaceDetailsByName(name, coordinates, undefined, nextSignal())
    handlePlaceResult(place)
    return
  }

  // Case 4: Coordinate-only lookup (new /place/coords/:lat/:lng format)
  if (typeof lat === 'string' && typeof lng === 'string') {
    const coordinates = {
      lat: parseFloat(lat),
      lng: parseFloat(lng),
    }

    await loadWithLocalFallback(`coords/${lat}/${lng}`, () =>
      fetchPlaceDetailsByCoordinates(
        coordinates.lat,
        coordinates.lng,
        undefined,
        nextSignal(),
      ),
    )
    return
  }

  // If we get here, we don't have valid parameters
  console.error('Invalid route parameters for place lookup')
}

/** Loads the place and, unless the user has since moved on, saves it to recents — fallbacks included. */
async function showPlace() {
  const path = route.path
  await loadPlace()
  if (route.path === path && currentPlace.value) recentsStore.recordPlace(currentPlace.value)
}

function handlePlaceResult(place: Partial<Place> | null) {
  // Add marker when place loads
  if (place && place.geometry) {
    const { lat, lng } = place.geometry.value.center

    if (lat && lng) {
      markerLngLat.value = new LngLat(lng, lat)
      removeMarker(MarkerIds.SELECTED_POI)
      addMarker(MarkerIds.SELECTED_POI, markerLngLat.value)

      // Update polygon layer with place data
      updatePlacePolygon(place)
      framePlace(place.geometry.value)
    }
  }
}

function framePlace({ type, bounds, center }: PlaceGeometry) {
  // Use different camera behavior based on geometry type
  if (bounds && ['polygon', 'multipolygon', 'linestring'].includes(type)) {
    // For geometries with bounds data, fit the view to the geometry area with padding
    // The map service will automatically account for obstructing UI elements
    // `map.service.fitBounds` computes a viewport-proportional,
    // obstruction-aware padding and caps maxZoom at 19 by default.
    fitBounds(bounds, {
      duration: 1200,
      easing: (t) => t * (2 - t), // easeOutQuad for smooth animation
    })
  } else {
    // For points or geometries without bounds, use traditional flyTo with appropriate zoom
    flyTo({
      center: new LngLat(center.lng, center.lat),
      zoom: type === 'point' ? PLACE_POINT_ZOOM : PLACE_AREA_ZOOM,
    })
  }
}

function returnToPlace() {
  if (currentPlace.value?.geometry) framePlace(currentPlace.value.geometry.value)
}

onMounted(showPlace)

// Watch route.path (not route.params): all place-identity params live in the
// path, while the active tab lives in route.query. vue-router 4 hands a fresh
// route.params object on every navigation, so watching it would re-run
// loadPlace() on query-only changes like tab switches, needlessly tearing down
// and rebuilding the marker, polygon, and camera.
watch(
  () => route.path,
  showPlace,
)

onReconnected(() => {
  if (!currentPlace.value || shownOffline.value) showPlace()
})

onUnmounted(() => {
  removeMarker(MarkerIds.SELECTED_POI)
  // Clear polygon when leaving place view
  updatePlacePolygon(null)
})
</script>

<template>
  <PlacePanel :place="currentPlace" :loading="loading" :offline="shownOffline" @retry="showPlace" />
  <OffscreenMarkerHint :lng-lat="markerLngLat" @select="returnToPlace" />
</template>
