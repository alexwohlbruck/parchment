import { storeToRefs } from 'pinia'
import { createSharedComposable } from '@vueuse/core'
import axios from 'axios'
import { useAppService } from '@/services/app.service'
import { api } from '@/lib/api'
import type { Place } from '@/types/place.types'
import type { Bookmark } from '@/types/library.types'
import type { SourceId } from '@/types/place.types'
import { SOURCE } from '@/lib/place/sources'
import { useSearchStore } from '@/stores/search.store'
import { usePlaceStore } from '@/stores/place/place.store'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { placeCache, buildPlaceCacheKey } from '@/services/place/place-cache'
import { useRecentsStore } from '@/stores/recents.store'
import { isSamePlace } from '@/lib/library/external-ids'
import { localPlace, placeIdExternalIds } from '@/lib/search/local-search'
import { packageIdFromPlaceId, packagePlaceAsPlace } from '@/lib/offline/search/package-place'
import { offlinePlace, searchOffline } from '@/services/offline/offline-engine.service'
import { haversineMeters } from '@/lib/geo/geo-line'
import { CURRENT_LOCATION_ID } from '@/lib/directions/current-location'
import type { IconPack } from '@/types/icon.types'

const SAME_STOP_METRES = 150

function placeService() {
  const { currentPlace, loading } = storeToRefs(usePlaceStore())
  const { toast } = useAppService()
  const inFlightPlaceRequests = new Map<string, Promise<Place | null>>()

  /**
   * Look up a place in the local search results store by ID
   */
  function findCachedPlace(placeId: string): Place | undefined {
    const searchStore = useSearchStore()
    return searchStore.searchResults.find(p => p.id === placeId)
  }

  /**
   * Issue the actual GET against /places/details and write the response into
   * the place cache. Centralised so foreground fetches and SWR background
   * revalidations share the same request shape.
   */
  async function fetchPlaceFromApi(
    cacheKey: string,
    queryParams: Record<string, string>,
    signal?: AbortSignal,
  ): Promise<Place | null> {
    const pending = inFlightPlaceRequests.get(cacheKey)
    if (pending) return pending

    const request = api
      .get<Place>('/places/details', { params: queryParams, signal })
      .then(response => {
        placeCache.set(cacheKey, response.data)
        return response.data
      })
      .finally(() => inFlightPlaceRequests.delete(cacheKey))

    inFlightPlaceRequests.set(cacheKey, request)
    return request
  }

  /** Warm place details without changing the visible place or loading state. */
  async function prefetchPlaceDetails(
    id: string,
    source: SourceId = SOURCE.OSM,
  ) {
    const queryParams = { source, id }
    const cacheKey = buildPlaceCacheKey(queryParams)
    const cached = placeCache.get(cacheKey)
    if (cached && !placeCache.isStale(cached)) return cached.data

    try {
      return await fetchPlaceFromApi(cacheKey, queryParams)
    } catch (error) {
      if (!axios.isCancel(error)) console.warn('Place prefetch failed:', error)
      return null
    }
  }

  /**
   * Fetch a place record without adopting it as the place the user is looking
   * at — no `currentPlace`, no recents entry, no loading spinner.
   *
   * Background enrichment (a directions waypoint filling in its own type,
   * hours and rating) needs the record but must not disturb the place view or
   * write a view the user never made.
   */
  async function lookupPlace(
    queryParams: Record<string, string>,
    signal?: AbortSignal,
  ): Promise<Place | null> {
    const cacheKey = buildPlaceCacheKey(queryParams)
    const cached = placeCache.get(cacheKey)
    if (cached) return cached.data

    try {
      return await fetchPlaceFromApi(cacheKey, queryParams, signal)
    } catch (e) {
      if (!axios.isCancel(e)) console.warn('Place lookup failed:', e)
      return null
    }
  }

  /**
   * Look up a place by the composite id the app routes on ("osm/node/123",
   * "coords/35.2/-80.8", "google/<id>"). Mirrors `getPlaceRoute`'s parsing:
   * everything before the first slash is the source, the rest is the id.
   * Returns null for ids nothing can be fetched for (current location,
   * bookmarks, locally-minted stubs).
   */
  const UNFETCHABLE_ID_PREFIXES = [CURRENT_LOCATION_ID, 'shared-wp-', 'coords/']

  async function lookupPlaceById(
    placeId: string,
    signal?: AbortSignal,
  ): Promise<Place | null> {
    if (UNFETCHABLE_ID_PREFIXES.some(prefix => placeId.startsWith(prefix))) {
      return null
    }
    const slash = placeId.indexOf('/')
    if (slash <= 0) return null
    return lookupPlace(
      { source: placeId.slice(0, slash), id: placeId.slice(slash + 1) },
      signal,
    )
  }

  /**
   * Stale-while-revalidate fetch shared by both the source/id and
   * coordinate lookup paths.
   *
   *   - Cache hit: render cached data immediately, kick off a background
   *     fetch if the entry is stale (don't block the UI on it).
   *   - Cache miss: foreground fetch with `loading=true`, surface errors
   *     via toast, fall back to `null` on failure.
   *
   * The shared `loading` ref is also reset to `false` on cache hit — a
   * rapid navigation could otherwise leave it stuck `true` from a prior
   * in-flight call.
   */
  async function fetchPlaceWithCache(
    queryParams: Record<string, string>,
    signal?: AbortSignal,
  ): Promise<Place | null> {
    const cacheKey = buildPlaceCacheKey(queryParams)
    const cached = placeCache.get(cacheKey)

    if (cached) {
      currentPlace.value = cached.data
      loading.value = false
      if (placeCache.isStale(cached)) {
        // Background revalidate — don't await. UI keeps cached render until
        // the fresh response lands. Errors are swallowed (no toast) since
        // we're updating content the user is already seeing.
        fetchPlaceFromApi(cacheKey, queryParams, signal)
          .then(fresh => {
            if (fresh) currentPlace.value = fresh
          })
          .catch(e => {
            if (!axios.isCancel(e)) {
              console.warn('Place revalidation failed:', e)
            }
          })
      }
      return cached.data
    }

    loading.value = true
    try {
      const data = await fetchPlaceFromApi(cacheKey, queryParams, signal)
      currentPlace.value = data ?? null
      return data
    } catch (e) {
      if (axios.isCancel(e)) return null
      console.error('Error fetching place details:', e)
      toast.error(e instanceof Error ? e.message : 'An error occurred', {
        cause: e,
      })
      currentPlace.value = null
      return null
    } finally {
      loading.value = false
    }
  }

  /**
   * Fetch place details using the new unified lookup endpoint
   */
  async function fetchPlaceDetails(
    id: string,
    source: SourceId = SOURCE.OSM,
    options?: {
      name?: string
      lat?: number
      lng?: number
      radius?: number
    },
    signal?: AbortSignal,
  ) {
    let queryParams: Record<string, string>

    if (source && id) {
      queryParams = { source, id }
    } else if (
      options?.name &&
      options?.lat !== undefined &&
      options?.lng !== undefined
    ) {
      queryParams = {
        name: options.name,
        lat: options.lat.toString(),
        lng: options.lng.toString(),
      }
      if (options.radius) queryParams.radius = options.radius.toString()
    } else {
      throw new Error(
        'Invalid parameters. Provide either source+id or name+lat+lng',
      )
    }

    return fetchPlaceWithCache(queryParams, signal)
  }

  /** Refetch the open place, skipping the cache, after something changed it server-side. */
  async function refreshPlaceDetails(id: string, source: SourceId = SOURCE.OSM) {
    const queryParams = { source, id }
    const fresh = await fetchPlaceFromApi(buildPlaceCacheKey(queryParams), queryParams)
    if (fresh) currentPlace.value = fresh
    return fresh
  }

  /**
   * Find a bookmark matching the place's external IDs
   */
  function findBookmarkPlace(partialPlace: Partial<Place>): Partial<Place> | undefined {
    if (!partialPlace.externalIds) return undefined
    const bookmarksStore = useBookmarksStore()
    const bookmark = bookmarksStore.bookmarks.find(b =>
      isSamePlace(partialPlace.externalIds!, b.externalIds),
    )
    if (!bookmark) return undefined

    const now = new Date().toISOString()
    return {
      ...partialPlace,
      name: bookmark.name
        ? { value: bookmark.name, sourceId: 'local', timestamp: now }
        : partialPlace.name,
      address: bookmark.address
        ? { value: { formatted: bookmark.address }, sourceId: 'local', timestamp: now }
        : partialPlace.address,
      geometry: {
        value: {
          type: 'point',
          center: { lat: bookmark.lat, lng: bookmark.lng },
        },
        sourceId: 'local',
        timestamp: now,
      },
    }
  }

  /**
   * Set partial place data immediately (for progressive loading).
   * Checks the search store and bookmarks store for cached place data.
   */
  function setPartialPlace(partialPlace: Partial<Place>) {
    if (partialPlace.id) {
      const cached = findCachedPlace(partialPlace.id)
      if (cached) {
        currentPlace.value = cached
        return
      }
    }

    const enriched = findBookmarkPlace(partialPlace)
    currentPlace.value = enriched ?? partialPlace
  }

  /**
   * Paint what the device already knows about `placeId` — a search result,
   * a saved place, a recent place, or the point a coordinate id names — so
   * the page has something to show before, or without, the server. Returns
   * the seeded place, or null when nothing local matched and the current
   * place was left alone.
   */
  function seedPlaceFromLocal(placeId: string): Partial<Place> | null {
    if (currentPlace.value?.id === placeId && currentPlace.value.geometry) {
      return currentPlace.value
    }

    const cached = findCachedPlace(placeId)
    if (cached) return (currentPlace.value = cached)

    const externalIds = placeIdExternalIds(placeId)
    const bookmark = useBookmarksStore().bookmarks.find(b =>
      isSamePlace(externalIds, b.externalIds),
    )
    if (bookmark) {
      return (currentPlace.value = localPlace({
        id: placeId,
        name: bookmark.name,
        lat: bookmark.lat,
        lng: bookmark.lng,
        address: bookmark.address,
        icon: bookmark.icon,
        iconPack: bookmark.iconPack,
        externalIds: { ...bookmark.externalIds, ...externalIds },
      }))
    }

    const recent = useRecentsStore().places.find(r => r.id === placeId)
    if (recent?.lat != null && recent.lng != null) {
      return (currentPlace.value = localPlace({
        id: placeId,
        name: recent.title,
        lat: recent.lat,
        lng: recent.lng,
        icon: recent.icon,
        iconPack: recent.iconPack as IconPack | undefined,
        externalIds,
      }))
    }

    if (placeId.startsWith('coords/')) {
      const [lat, lng] = placeId.slice('coords/'.length).split('/').map(Number)
      if (Number.isFinite(lat) && Number.isFinite(lng)) {
        return (currentPlace.value = localPlace({
          id: placeId,
          name: `${lat}, ${lng}`,
          lat,
          lng,
          placeType: 'Coordinates',
          externalIds,
        }))
      }
    }

    return null
  }

  /**
   * The place as a saved area holds it, for opening a page with no connection.
   * A station the map or a recent names by its OSM id is matched to the saved
   * stop of the same name beside it, which carries the departures.
   */
  async function seedPlaceFromOffline(placeId: string, known?: Partial<Place> | null): Promise<Partial<Place> | null> {
    const id = packageIdFromPlaceId(placeId)
    const row = id ? await offlinePlace(id).catch(() => null) : null
    if (row) return (currentPlace.value = packagePlaceAsPlace(row))
    const name = known?.name?.value
    const center = known?.geometry?.value?.center
    if (!known || !name || !center) return null
    const nearby = await searchOffline(name, center, 5).catch(() => [])
    const stop = nearby.find(p => p.transit && haversineMeters(center.lat, center.lng, p.lat, p.lng) < SAME_STOP_METRES)
    return stop ? (currentPlace.value = { ...known, widgets: packagePlaceAsPlace(stop).widgets }) : null
  }

  /**
   * Fetch place details by name near a coordinate — the fallback for a place
   * that has a label but no id we can look up (a geocoder hit whose source we
   * can't resolve to a provider route).
   *
   * Kept separate from `fetchPlaceDetails` rather than threaded through its
   * options: that function defaults `source` to `osm`, so passing `undefined`
   * still produced `?source=osm&id=<the name>` and the backend rejected it as a
   * malformed OSM id.
   */
  async function fetchPlaceDetailsByName(
    name: string,
    coordinates: { lat: number; lng: number },
    options?: { radius?: number },
    signal?: AbortSignal,
  ): Promise<Place | null> {
    const queryParams: Record<string, string> = {
      name,
      lat: coordinates.lat.toString(),
      lng: coordinates.lng.toString(),
    }
    if (options?.radius) queryParams.radius = options.radius.toString()

    return fetchPlaceWithCache(queryParams, signal)
  }

  /**
   * Fetch place details by coordinates with enrichment
   */
  async function fetchPlaceDetailsByCoordinates(
    lat: number,
    lng: number,
    /** `inside`: only a place whose area holds the point, else its address (where the user stands). */
    options?: { radius?: number; inside?: boolean },
    signal?: AbortSignal,
  ): Promise<Place | null> {
    const queryParams: Record<string, string> = {
      lat: lat.toString(),
      lng: lng.toString(),
    }
    if (options?.radius) queryParams.radius = options.radius.toString()
    if (options?.inside) queryParams.inside = 'true'

    return fetchPlaceWithCache(queryParams, signal)
  }

  function clearPlace() {
    currentPlace.value = null
  }

  function setBookmarkStatus(
    bookmark: Bookmark | null,
    collectionIds: string[] | null,
  ) {
    if (currentPlace.value) {
      // Convert date strings to Date objects before assigning
      const bookmarkToAssign = bookmark
        ? {
            ...bookmark,
            createdAt: new Date(bookmark.createdAt),
            updatedAt: new Date(bookmark.updatedAt),
            address: bookmark.address ?? null,
            frequentType: bookmark.frequentType ?? null,
            // Server's column is NOT NULL with a default — older bookmark
            // payloads from the API may still arrive without the field
            // until the next refetch, so coerce to the schema default.
            iconPack: bookmark.iconPack ?? 'lucide',
          }
        : undefined

      currentPlace.value.bookmark = bookmarkToAssign
      currentPlace.value.collectionIds = collectionIds ?? undefined
    }
  }

  return {
    currentPlace,
    loading,
    prefetchPlaceDetails,
    fetchPlaceDetails,
    refreshPlaceDetails,
    lookupPlace,
    lookupPlaceById,
    fetchPlaceDetailsByName,
    fetchPlaceDetailsByCoordinates,
    setPartialPlace,
    seedPlaceFromLocal,
    seedPlaceFromOffline,
    findCachedPlace,
    clearPlace,
    setBookmarkStatus,
  }
}

export const usePlaceService = createSharedComposable(placeService)
