import {
  SearchResult,
  SearchOptions,
  SearchResponse,
  AutocompleteResponse,
} from '../../types/search.types'
import { Place } from '../../types/place.types'
import type { Language } from '../../lib/i18n/i18n.types'
// Import existing services
import { searchBookmarks as searchBookmarksService } from '../library/bookmarks.service'
import { lookupPlacesByNameAndLocation } from '../place/place-lookup.service'
import { categoryService } from './category.service'
import { classifyQuery } from './query-intent.service'
import {
  IntegrationCapabilityId,
  MapBounds,
  type BrandSummary,
} from '../../types/integration.types'
import { integrationManager } from '../integrations'
import { getBrandSuggestions } from './brand.service'
import { getPlaceGroup } from '../../lib/category/place-groups'
import { isDestination, isPlacePermanentlyClosed } from '../../lib/place/place-tags'
import { resolveCoordinateQuery } from './coordinate-search.service'
import { confidentMatch, normalizeName } from '../../lib/search/confident-match'
import {
  PresetFilter,
  combinePresetFilters,
  derivePresetFilter,
  interleaveUnique,
  mergeNearest,
} from '../../lib/search/preset-filters'
import {
  convertBookmarkToSearchResult,
  convertBrandToSearchResult,
  convertPlaceToSearchResult,
  convertPresetToSearchResult,
  convertToAutocompleteResult,
} from '../../lib/search/search-result'

/** Relevance of a partial brand match when a place is named exactly what was
 *  typed: below the first five places (0.90 down to 0.82). */
const BRAND_BELOW_NAMED_PLACE = 0.8

/**
 * Relevance subtracted from a permanently closed place, large enough to drop it
 * below the whole live-place band (which spans 0.9 down) regardless of rank.
 */
const PERMANENTLY_CLOSED_PENALTY = 1

/** A what3words square far from the map, typed as plain words: kept, but below real matches. */
const TENTATIVE_COORDINATE_RELEVANCE = 0.1

/** A house number followed by a word: "350 5th Ave", "12b Elm St". */
const ADDRESS_QUERY = /^\s*\d+[a-z]?\s+\S/i

/** A name ending in a street type: "Elm Street", "Michigan Ave". */
const STREET_QUERY =
  /\S\s+(st|street|av|ave|avenue|blvd|boulevard|rd|road|dr|drive|ln|lane|ct|court|pl|place|pkwy|parkway|hwy|highway|way|cir|circle|ter|terrace)\.?\s*$/i

/**
 * Main search function that combines all sources
 */
export async function search(
  userId: string,
  options: SearchOptions,
  language: Language = 'en-US',
  signal?: AbortSignal,
): Promise<SearchResponse | AutocompleteResponse> {
  const {
    query,
    lat,
    lng,
    radius = 10000,
    maxResults = 50,
    autocomplete = false,
  } = options

  // Collect all results with normalized relevance scores (0-1) for interleaving
  const scoredResults: Array<{ result: SearchResult; relevance: number }> = []

  // A query naming a point (coordinates, a plus code, a what3words address)
  // gets a synthetic result for that point, ahead of everything else.
  if (query) {
    const reference = lat != null && lng != null ? { lat, lng } : undefined
    const coords = await resolveCoordinateQuery(query, reference)
    if (coords) {
      const coordId = `coords/${coords.lat}/${coords.lng}`
      const timestamp = new Date().toISOString()
      scoredResults.push({
        result: {
          id: coordId,
          type: 'place',
          title: coords.title,
          description: coords.description,
          icon: 'MapPin',
          iconPack: 'lucide',
          metadata: {
            place: {
              id: coordId,
              externalIds: {},
              name: { value: coords.title, sourceId: 'input', timestamp },
              description: null,
              placeType: { value: coords.kind, sourceId: 'input', timestamp },
              icon: { icon: 'MapPin', iconPack: 'lucide' as const },
              geometry: {
                value: {
                  type: 'point',
                  center: { lat: coords.lat, lng: coords.lng },
                },
                sourceId: 'input',
                timestamp,
              },
              photos: [],
              address: null,
              contactInfo: { phone: null, email: null, website: null, websites: null, socials: {} },
              openingHours: null,
              amenities: {},
              tags: {},
              summary: null,
              sources: [],
              lastUpdated: timestamp,
              createdAt: timestamp,
            } as any,
          },
        },
        relevance: coords.tentative ? TENTATIVE_COORDINATE_RELEVANCE : 1.0,
      })
    }
  }

  // Search presets/categories (only for 1+ character queries)
  if (query && query.length > 0) {
    const scoredPresets = categoryService.searchCategoriesWithScores(
      query,
      language,
      Math.min(5, maxResults),
    )
    for (const { category, score } of scoredPresets) {
      // Normalize category score to 0-1 range (max raw score ~1050)
      const relevance = Math.min(score / 1000, 1)
      scoredResults.push({
        result: convertPresetToSearchResult(category),
        relevance,
      })
    }
  }

  // Recents (searches + viewed places) are client-side and end-to-end
  // encrypted, so the server can't surface them here — see web/src/lib/recents.

  // Bookmarks, external place lookup, and brand suggestions are independent —
  // run them concurrently so no one leg's latency delays the others.
  const [userBookmarks, places, brands] = await Promise.all([
    searchBookmarksService(userId, query),
    // External places via place service (only for 1+ character queries)
    query && query.length > 0 && lat && lng
      ? lookupPlacesByNameAndLocation(
          query,
          { lat, lng },
          {
            radius,
            autocomplete,
            userId,
            language,
            signal,
          },
        )
      : Promise.resolve([]),
    // Brand suggestions from the catalog (gated ≥2 chars; empty if unavailable)
    query && query.trim().length >= 2
      ? getBrandSuggestions(query, 3)
      : Promise.resolve([] as BrandSummary[]),
  ])

  for (let i = 0; i < userBookmarks.length; i++) {
    // Bookmarks are pre-sorted by relevance; assign decreasing score
    scoredResults.push({
      result: convertBookmarkToSearchResult(userBookmarks[i]),
      relevance: 1.0 - i * 0.05,
    })
  }

  for (let i = 0; i < places.length; i++) {
    // Places are pre-sorted by relevance from the integration;
    // assign decreasing score starting at 0.9 (slightly below exact category match)
    const relevance = 0.9 - i * 0.02

    // Permanently closed places stay searchable — someone looking for a place
    // that shut down still wants to find out that it shut down — but they sort
    // below everything still trading, so they never take a top slot.
    scoredResults.push({
      result: convertPlaceToSearchResult(places[i]),
      relevance: isPlacePermanentlyClosed(places[i])
        ? relevance - PERMANENTLY_CLOSED_PENALTY
        : relevance,
    })
  }

  // Brand suggestions: an exact-name brand pins above the individual locations
  // (places top out at 0.9); a fuzzy brand match sits just alongside them,
  // except under a street or address, where it only pushes those results down.
  //
  // When a place is named exactly what was typed, that place is what the user
  // means, and a brand that only starts with the same word comes after the
  // first few places instead: "austin" put Austin Bank (4 locations) second,
  // under the city, and "portland" did the same with Portland Glass.
  if (brands.length > 0) {
    const qNorm = normalizeName(query || '')
    const streetQuery = ADDRESS_QUERY.test(query || '') || STREET_QUERY.test(query || '')
    const placeNamedAsTyped = scoredResults.some(
      (s) => s.result.type === 'place' && normalizeName(s.result.title || '') === qNorm,
    )
    for (let i = 0; i < brands.length; i++) {
      const exact = normalizeName(brands[i].name) === qNorm
      if (!exact && streetQuery) continue
      scoredResults.push({
        result: convertBrandToSearchResult(brands[i]),
        relevance: exact
          ? 0.97
          : (placeNamedAsTyped ? BRAND_BELOW_NAMED_PLACE : 0.9) - i * 0.02,
      })
    }
  }

  // Sort all results by relevance (descending) to interleave types naturally
  scoredResults.sort((a, b) => b.relevance - a.relevance)

  const allResults = scoredResults.map((s) => s.result)

  // Apply result limit
  const limitedResults = allResults.slice(0, maxResults)

  const intent = classifyQuery(query, {
    language,
    resultTitles: limitedResults.map((r) => r.title),
  })

  if (autocomplete) {
    return {
      query,
      results: limitedResults.map(convertToAutocompleteResult),
      totalCount: allResults.length,
      intent,
    } as AutocompleteResponse
  }

  return {
    query,
    results: limitedResults,
    totalCount: allResults.length,
    intent,
    match: confidentMatch(
      query,
      scoredResults.slice(0, maxResults),
      lat != null && lng != null ? { lat, lng } : undefined,
    ),
  } as SearchResponse
}

export interface CategorySearchOptions {
  bounds: MapBounds
  limit?: number
  offset?: number
  sort?: 'relevance' | 'distance' | 'name'
  filter?: {
    access?: string[]
    fee?: 'yes' | 'no'
    hasHours?: boolean
  }
  tags?: Record<string, string>
}

/**
 * One filter per way a place can match the preset. Most presets have one; a
 * preset with `tagSets` (outdoor seating: `yes`, `garden`, `terrace`, …) has
 * one per set, since barrelman's tag filter is exact containment. A group
 * gathers its members' filters.
 */
function derivePresetFilters(presetId: string): PresetFilter[] {
  const group = getPlaceGroup(presetId)
  if (group) {
    return group.members.flatMap((member) =>
      typeof member === 'string'
        ? derivePresetFilters(member)
        : [derivePresetFilter('', member)],
    )
  }
  const preset = categoryService.getCategoryById(presetId)
  const tagSets = preset?.tagSets?.length
    ? preset.tagSets
    : [(preset?.tags || {}) as Record<string, string>]
  return tagSets.map((tags) => derivePresetFilter(presetId, tags))
}

/** The browse requests one page of `presetId` fans out to, before any widening. */
export function presetBrowseFilters(presetId: string): PresetFilter[] {
  return combinePresetFilters(derivePresetFilters(presetId))
}

/**
 * Search by category/preset using available integrations
 */
export async function searchByCategory(
  presetId: string,
  options: CategorySearchOptions,
): Promise<Place[]> {
  if (!presetId) {
    return []
  }

  const integrationRecords = integrationManager.getConfiguredIntegrationsByCapability(
    IntegrationCapabilityId.SEARCH_CATEGORY,
  )

  const preferredIntegration = integrationRecords[0]

  if (!preferredIntegration) {
    return [] // TODO: Return useful error to client
  }

  const integration =
    integrationManager.getCachedIntegrationInstance(preferredIntegration)

  if (!integration) {
    return [] // TODO: Return useful error to client
  }

  const searchCapability = integration.capabilities.searchCategory

  if (!searchCapability?.searchByCategory) {
    throw new Error(
      `Integration ${integration.integrationId} does not support category search`,
    )
  }

  const filters = presetBrowseFilters(presetId)

  const run = ({ categoryIds, filterTags }: PresetFilter, limit?: number, offset?: number) => {
    const mergedTags = { ...filterTags, ...options.tags }
    return searchCapability.searchByCategory(categoryIds, options.bounds, {
      limit,
      offset,
      filterTags: Object.keys(mergedTags).length > 0 ? mergedTags : undefined,
      sort: options.sort,
      filter: options.filter,
    })
  }

  const tagOnly = filters.some((filter) => !filter.categoryIds.length)
  if (filters.length === 1 && !tagOnly) {
    return run(filters[0], options.limit, options.offset)
  }

  // No filter's own page lines up with the merged one, so each fetches up to
  // the end of the requested page. A tag-only browse also brings back roads and
  // platforms that get dropped, so it fetches twice that.
  const limit = options.limit ?? 20
  const offset = options.offset ?? 0
  const fetchCount = (offset + limit) * (tagOnly ? 2 : 1)
  const lists = await Promise.all(filters.map(async (filter) => {
    const places = await run(filter, fetchCount, 0)
    return filter.categoryIds.length ? places : places.filter(isDestination)
  }))
  return mergeNearest(lists, options.bounds).slice(offset, offset + limit)
}

/**
 * Search along a route corridor using available integrations
 */
export interface RouteSearchOptions {
  query?: string
  buffer?: number
  categories?: string[]
  tags?: Record<string, string>
  limit?: number
  semantic?: boolean
  autocomplete?: boolean
}

export async function searchAlongRoute(
  route: { type: 'LineString'; coordinates: number[][] },
  options: RouteSearchOptions = {},
): Promise<Place[]> {
  const integrationRecords =
    integrationManager.getConfiguredIntegrationsByCapability(
      IntegrationCapabilityId.SEARCH_ALONG_ROUTE,
    )

  const preferredIntegration = integrationRecords[0]
  if (!preferredIntegration) return []

  const integration =
    integrationManager.getCachedIntegrationInstance(preferredIntegration)
  if (!integration) return []

  const capability = integration.capabilities.searchAlongRoute
  if (!capability?.searchAlongRoute) {
    throw new Error(
      `Integration ${integration.integrationId} does not support route search`,
    )
  }

  const run = (categories: string[] | undefined, filterTags: Record<string, string> = {}) => {
    const tags = { ...filterTags, ...options.tags }
    return capability.searchAlongRoute(route, {
      ...options,
      categories,
      tags: Object.keys(tags).length ? tags : undefined,
    })
  }

  if (!options.categories?.length) return run(undefined)

  const filters = combinePresetFilters(options.categories.flatMap(derivePresetFilters))
  if (filters.length === 1 && filters[0].categoryIds.length) {
    return run(filters[0].categoryIds, filters[0].filterTags)
  }
  const lists = await Promise.all(filters.map(async ({ categoryIds, filterTags }) => {
    if (categoryIds.length) return run(categoryIds, filterTags)
    return (await run(undefined, filterTags)).filter(isDestination)
  }))
  return interleaveUnique(lists).slice(0, options.limit ?? 20)
}
