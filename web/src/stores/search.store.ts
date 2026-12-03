import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import type { Place } from '@/types/place.types'
import type { MapBounds } from '@/types/map.types'
import type { FilterOption } from '@/types/search.types'
import { useMapStore } from '@/stores/map/map.store'
import { useGeolocationService } from '@/services/device/geolocation.service'
import {
  FILTER_DEFINITIONS,
  HOURS_FILTER_ID,
  SORT_DEFINITIONS,
  generateFiltersFromFields,
  type FilterDef,
  type SortDef,
  type SortContext,
  type FieldDefinition,
} from '@/lib/search/search-filters'
import { resolveMapCenter } from '@/lib/map/camera/map-camera'
import { matchesHoursFilter, parseHoursFilter, type HoursFilter } from '@/lib/search/hours-filter'

export const useSearchStore = defineStore('search', () => {
  // Core search state
  const searchResults = ref<Place[]>([])
  const isSearching = ref(false)
  const isMapRefreshing = ref(false)
  const searchError = ref<string | null>(null)
  const hoveredPlaceId = ref<string | null>(null)

  // "Search this area" state — set when map moves and user lacks auto-refresh
  const pendingAreaSearch = ref(false)
  // Incremented when the map overlay button is clicked; Search.vue watches this to trigger performSearch
  const areaSearchRequestId = ref(0)

  // Search metadata
  const searchQuery = ref<string | null>(null)
  const searchType = ref<'text' | 'category' | 'brand' | 'overpass'>('text')
  const lastSearchBounds = ref<MapBounds | null>(null)
  const lastMaxResults = ref<number | null>(null)
  const lastResultCount = ref<number>(0)

  // ── Filter / Sort / Search context state ────────────────────────────────
  const filters = ref<Record<string, any>>({})
  const sortBy = ref<string>('relevance')
  const categoryFields = ref<FieldDefinition[]>([])
  const searchContext = ref<'map' | 'nearby'>('map')

  // Computed values
  const hasResults = computed(() => searchResults.value.length > 0)
  const isLoading = computed(() => isSearching.value || isMapRefreshing.value)
  const hitMaxResults = computed(() => {
    return lastMaxResults.value !== null &&
           lastResultCount.value >= lastMaxResults.value
  })

  // ── All filter defs (hardcoded + auto-generated from category fields) ──
  const allFilterDefs = computed<FilterDef[]>(() => [
    ...FILTER_DEFINITIONS,
    ...generateFiltersFromFields(categoryFields.value),
  ])

  // ── Available filters & sorts based on current result set ──────────────
  const activeFilterDefs = computed<FilterDef[]>(() =>
    allFilterDefs.value.filter(def => def.isAvailable(searchResults.value)),
  )

  function getSortContext(): SortContext {
    const mapStore = useMapStore()
    const geo = useGeolocationService()
    const mapCenter = resolveMapCenter(mapStore.mapCamera.center)
    const ll = geo.lngLat.value
    return {
      mapCenter,
      userLocation: ll ? [ll.lng, ll.lat] : null,
    }
  }

  const activeSortDefs = computed<SortDef[]>(() => {
    const ctx = getSortContext()
    return SORT_DEFINITIONS.filter(def => def.isAvailable(searchResults.value, ctx))
  })

  const dynamicFilterOptions = computed<Record<string, FilterOption[]>>(() => {
    const options: Record<string, FilterOption[]> = {}
    for (const def of activeFilterDefs.value) {
      if (def.getOptions) {
        options[def.id] = def.getOptions(searchResults.value)
      }
    }
    return options
  })

  // ── Filtered & sorted results ──────────────────────────────────────────
  const hoursFilter = computed(() => parseHoursFilter(filters.value[HOURS_FILTER_ID]))
  const hoursMatch = (place: Place, hours: HoursFilter) =>
    matchesHoursFilter(place.openingHours?.value, hours, place.timezone)

  const filteredSearchResults = computed<Place[]>(() => {
    const defs = allFilterDefs.value
    let results = searchResults.value.filter(place =>
      defs.every(def => {
        const value = filters.value[def.id] ?? def.defaultValue
        return def.match(place, value)
      }),
    )

    const sortDef = SORT_DEFINITIONS.find(s => s.id === sortBy.value)
    if (sortDef && sortDef.id !== 'relevance') {
      const ctx = getSortContext()
      // When searching nearby, use user location as the distance reference
      if (sortDef.id === 'distance' && searchContext.value === 'nearby' && ctx.userLocation) {
        ctx.mapCenter = ctx.userLocation
      }
      results = [...results].sort((a, b) => sortDef.compare(a, b, ctx))
    }

    const hours = hoursFilter.value
    if (hours) {
      const listed = results.filter(place => hoursMatch(place, hours) === true)
      const unlisted = results.filter(place => hoursMatch(place, hours) !== true)
      results = [...listed, ...unlisted]
    }

    return results
  })

  /** Where results that list no hours begin, while filtering by hours. */
  const unlistedHoursStart = computed<number | null>(() => {
    const hours = hoursFilter.value
    if (!hours) return null
    const index = filteredSearchResults.value.findIndex(place => hoursMatch(place, hours) === null)
    return index === -1 ? null : index
  })

  /** What an hours filter would leave of the current results, before it is applied. */
  function previewHoursFilter(value: string): { matches: number; unlisted: number } {
    const hours = parseHoursFilter(value)
    const others = allFilterDefs.value.filter(def => def.id !== HOURS_FILTER_ID)
    let matches = 0
    let unlisted = 0
    if (!hours) return { matches, unlisted }
    for (const place of searchResults.value) {
      if (!others.every(def => def.match(place, filters.value[def.id] ?? def.defaultValue))) continue
      const match = hoursMatch(place, hours)
      if (match === true) matches++
      else if (match === null) unlisted++
    }
    return { matches, unlisted }
  }

  const hasActiveFilters = computed(() =>
    allFilterDefs.value.some(def => {
      const value = filters.value[def.id]
      if (value === undefined || value === null) return false
      if (value === def.defaultValue) return false
      if (Array.isArray(value) && value.length === 0) return false
      return true
    }) || sortBy.value !== 'relevance',
  )

  const serverFilterParams = computed(() => {
    const filterObj: Record<string, any> = {}
    const tagsObj: Record<string, string> = {}
    for (const def of allFilterDefs.value) {
      const value = filters.value[def.id] ?? def.defaultValue
      const serverFilter = def.toServerFilter?.(value)
      if (!serverFilter) continue
      for (const [k, v] of Object.entries(serverFilter)) {
        if (k.startsWith('tag:')) {
          tagsObj[k.slice(4)] = v as string
        } else {
          filterObj[k] = v
        }
      }
    }
    const sortDef = SORT_DEFINITIONS.find(s => s.id === sortBy.value)
    return {
      sort: sortDef?.serverValue || undefined,
      filter: Object.keys(filterObj).length > 0 ? filterObj : undefined,
      tags: Object.keys(tagsObj).length > 0 ? tagsObj : undefined,
    }
  })

  // ── Actions ────────────────────────────────────────────────────────────
  function setSearchResults(places: Place[]) {
    searchResults.value = places
    lastResultCount.value = places.length
    searchError.value = null
  }

  /** Append a page of results (scroll pagination), de-duplicated by id. */
  function appendSearchResults(places: Place[]) {
    const seen = new Set(searchResults.value.map(p => p.id))
    const fresh = places.filter(p => !seen.has(p.id))
    if (fresh.length) searchResults.value = [...searchResults.value, ...fresh]
    lastResultCount.value = searchResults.value.length
  }

  function setCategoryFields(fields: FieldDefinition[]) {
    categoryFields.value = fields
  }

  function clearSearchResults() {
    searchResults.value = []
    lastResultCount.value = 0
    lastMaxResults.value = null
    searchError.value = null
    hoveredPlaceId.value = null
    categoryFields.value = []
    pendingAreaSearch.value = false
    resetFilters()
  }

  function setSearchLoading(loading: boolean) {
    isSearching.value = loading
  }

  function setMapRefreshing(refreshing: boolean) {
    isMapRefreshing.value = refreshing
  }

  function setSearchError(error: string | null) {
    searchError.value = error
  }

  function setHoveredPlace(placeId: string | null) {
    hoveredPlaceId.value = placeId
  }

  function setSearchQuery(query: string | null) {
    searchQuery.value = query
  }

  function setSearchType(type: 'text' | 'category' | 'brand' | 'overpass') {
    searchType.value = type
  }

  function setLastSearchBounds(bounds: MapBounds | null) {
    lastSearchBounds.value = bounds
  }

  function setLastMaxResults(maxResults: number | null) {
    lastMaxResults.value = maxResults
  }

  function addSearchResult(place: Place) {
    const exists = searchResults.value.find(p => p.id === place.id)
    if (!exists) {
      searchResults.value.push(place)
    }
  }

  function removeSearchResult(placeId: string) {
    const index = searchResults.value.findIndex(p => p.id === placeId)
    if (index !== -1) {
      searchResults.value.splice(index, 1)
    }
  }

  function setFilter(id: string, value: any) {
    filters.value = { ...filters.value, [id]: value }
  }

  function setSortBy(id: string) {
    sortBy.value = id
  }

  function setSearchContext(ctx: 'map' | 'nearby') {
    searchContext.value = ctx
  }

  function resetFilters() {
    filters.value = {}
    sortBy.value = 'relevance'
  }

  function setPendingAreaSearch(pending: boolean) {
    pendingAreaSearch.value = pending
  }

  function requestAreaSearch() {
    areaSearchRequestId.value++
  }

  return {
    // State
    searchResults,
    isSearching,
    isMapRefreshing,
    searchError,
    hoveredPlaceId,
    searchQuery,
    searchType,
    lastSearchBounds,
    lastMaxResults,
    lastResultCount,
    filters,
    sortBy,
    categoryFields,
    searchContext,
    pendingAreaSearch,
    areaSearchRequestId,

    // Computed
    hasResults,
    isLoading,
    hitMaxResults,
    activeFilterDefs,
    activeSortDefs,
    dynamicFilterOptions,
    filteredSearchResults,
    unlistedHoursStart,
    hasActiveFilters,
    serverFilterParams,

    // Actions
    setSearchResults,
    appendSearchResults,
    setCategoryFields,
    clearSearchResults,
    setSearchLoading,
    setMapRefreshing,
    setSearchError,
    setHoveredPlace,
    setSearchQuery,
    setSearchType,
    setLastSearchBounds,
    setLastMaxResults,
    addSearchResult,
    removeSearchResult,
    setFilter,
    previewHoursFilter,
    setSortBy,
    setSearchContext,
    resetFilters,
    setPendingAreaSearch,
    requestAreaSearch,
  }
})
