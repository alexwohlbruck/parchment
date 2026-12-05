import type { Place } from '../../types/place.types'
import { type Language } from '../../lib/i18n/i18n.types'
import {
  mergePlacesCollection,
  shouldMergePlaces,
} from '../../lib/place/place-merge'
import { Source, SOURCE } from '../../constants/sources'
import { findBookmarkByExternalIds } from '../library/bookmarks.service'
import { integrationManager } from '../integrations'
import { IntegrationCapabilityId } from '../../types/integration.types'
import { getWebPlace } from '../web-place/web-place.service'
import { listedWebPlace } from '../web-place/web-place-listings.service'
import { User } from '../../schema/users.schema'
import { isTransitStop } from '../../lib/transit/stop-tags'
import { getPlaceOsmTags } from '../../lib/place/place-tags'
import { logError, logger } from '../../lib/logger'

/** True for an aborted/cancelled request (axios CanceledError or DOM AbortError). */
export function isAbortError(error: unknown): boolean {
  const code = (error as { code?: string })?.code
  const name = (error as { name?: string })?.name
  return code === 'ERR_CANCELED' || name === 'CanceledError' || name === 'AbortError'
}

/**
 * Check if a place is a transit stop using both place type and OSM tags
 */
export function isPlaceTransitStop(place: Place): boolean {
  const placeType = place.placeType.value
  const osmTags = getPlaceOsmTags(place)
  return isTransitStop(placeType, osmTags)
}

// TODO: Move this to more relevant file (merge service?)
/**
 * Add bookmark information to places
 */
async function addBookmarkInfo(places: Place[], userId: string): Promise<void> {
  try {
    for (const place of places) {
      if (place.externalIds) {
        const bookmarkInfo = await findBookmarkByExternalIds(
          place.externalIds,
          userId,
        )
        if (bookmarkInfo) {
          place.bookmark = bookmarkInfo.bookmark
          place.collectionIds = bookmarkInfo.collectionIds
        }
      }
    }
  } catch (error) {
    logError('Error adding bookmark information', error)
  }
}

/**
 * Look up a place by ID from a given source
 *
 * @param source The source ID (e.g., SOURCE.GOOGLE, SOURCE.OSM)
 * @param placeId The provider-specific ID for the place
 * @param options Optional parameters including language for localized results
 * @returns Provider-specific place data or null if not found
 */
export async function lookupPlaceById(
  source: Source,
  placeId: string,
  options?: { language?: Language },
): Promise<Place | null> {
  try {
    logger.debug(`[lookupPlaceById] Looking up source=${source}, placeId=${placeId}`)
    if (source === SOURCE.WEB) return (await getWebPlace(placeId)) ?? (await listedWebPlace(`${SOURCE.WEB}/${placeId}`))
    const integrationRecord =
      integrationManager.getConfiguredIntegrationForSource(
        source,
        IntegrationCapabilityId.PLACE_INFO,
      )

    if (!integrationRecord) {
      logger.debug(`[lookupPlaceById] No integration found for source=${source} with PLACE_INFO capability`)
      return null
    }

    logger.debug(`[lookupPlaceById] Found integration: ${integrationRecord.integrationId}`)
    const integration =
      integrationManager.getCachedIntegrationInstance(integrationRecord)
    if (!integration) {
      logger.debug(`[lookupPlaceById] Integration instance not cached`)
      return null
    }

    logger.debug(`[lookupPlaceById] Calling getPlaceInfo...`)
    return (
      (await integration.capabilities.placeInfo?.getPlaceInfo(
        placeId,
        options,
      )) ?? null
    )
  } catch (error) {
    logError(`[lookupPlaceById] Error`, error)
    return null
  }
}

/** 
 * Look up a place by name/coordinates on all available providers
 *
 * @param name The name of the place
 * @param coordinates The coordinates of the place
 * @param options Optional parameters including radius and source blacklist
 * @returns Array of Place objects from all providers
 */
// TODO: Full implementation for search results instead of autocomplete results
export async function lookupPlacesByNameAndLocation(
  name: string,
  coordinates: { lat: number; lng: number },
  options?: {
    autocomplete?: boolean
    radius?: number
    sourceBlacklist?: Source[]
    /** Only ask integrations that serve one of these sources. */
    onlySources?: Source[]
    userId?: User['id']
    language?: Language
    /** Aborts the upstream provider request when the client disconnects. */
    signal?: AbortSignal
  },
): Promise<Place[]> {
  try {
    const {
      radius = 500,
      sourceBlacklist = [],
      onlySources,
      autocomplete = false,
      language,
      signal,
    } = options || {}

    const allIntegrationRecords = integrationManager
      .getConfiguredIntegrationsByCapability(
        autocomplete
          ? IntegrationCapabilityId.AUTOCOMPLETE
          : IntegrationCapabilityId.SEARCH,
      )
      .filter((integrationRecord) => {
        // Get the cached integration instance to check sources
        const integration =
          integrationManager.getCachedIntegrationInstance(integrationRecord)
        // Filter out integrations whose sources are in the blacklist
        return (
          !integration?.sources?.some((source: Source) => sourceBlacklist.includes(source)) &&
          (!onlySources || integration?.sources?.some((source: Source) => onlySources.includes(source)))
        )
      })

    // For autocomplete, only use the single highest-priority integration.
    // Querying multiple integrations in parallel means the slowest one determines
    // total latency — unnecessary for typing-speed autocomplete where the primary
    // integration (Barrelman) covers everything we need.
    const integrationRecords = autocomplete
      ? allIntegrationRecords.slice(0, 1)
      : allIntegrationRecords

    if (integrationRecords.length === 0) {
      // TODO: Return useful error to client
      return []
    }

    const searchPromises = integrationRecords.map(async (integrationRecord) => {
      const integration =
        integrationManager.getCachedIntegrationInstance(integrationRecord)
      if (!integration) return null

      if (autocomplete) {
        return integration.capabilities.autocomplete?.getAutocomplete(
          name,
          coordinates.lat,
          coordinates.lng,
          { radius, language, signal },
        )
      } else {
        return integration.capabilities.search?.searchPlaces(
          name,
          coordinates.lat,
          coordinates.lng,
          { radius, language, signal },
        )
      }
    })

    // One provider's outage leaves the others' results standing.
    const results = (await Promise.allSettled(searchPromises))
      .flatMap((outcome) => {
        if (outcome.status === 'fulfilled') return outcome.value ?? []
        if (!isAbortError(outcome.reason)) logError('Place search failed at one provider', outcome.reason)
        return []
      })
      .filter(
        (result): result is Place => result !== null && result !== undefined,
      )

    // Preserve the order returned by integrations — they already rank results
    // by text relevance × proximity.  Re-sorting by pure distance here would
    // destroy that ranking (e.g. "Days Inn Near Carowinds" at 6 km beating
    // "Carowinds" theme park at 16 km despite being a worse text match).
    return mergePlacesCollection(results)
  } catch (error) {
    // A client disconnect (user kept typing → request aborted) surfaces as a
    // CanceledError. That's expected control flow, not a failure — return
    // quietly without logging noise.
    if (isAbortError(error)) return []
    logError('Error looking up places by name and coordinates', error)
    return []
  }
}

/**
 * Look up a place by name/coordinates
 * Uses lookupPlacesByNameAndCoordinates and fetches the best result
 *
 * @param name The name of the place
 * @param coordinates The coordinates of the place
 * @param options Optional parameters including userId, radius, language and source blacklist
 * @returns A deduplicated Place object
 */
export async function lookupPlaceByNameAndLocation(
  name: string,
  coordinates: { lat: number; lng: number },
  options?: {
    autocomplete?: boolean
    userId?: User['id']
    radius?: number
    sourceBlacklist?: Source[]
    language?: Language
    /** Only return a result that is this same place, not merely the top hit for its name. */
    sameAs?: Place
  },
): Promise<Place | null> {
  const startTime = Date.now()
  logger.debug(`[PERF] Third party place lookup: ${name} at ${coordinates.lat},${coordinates.lng}`)
  
  try {
    const {
      userId,
      radius = 500,
      sourceBlacklist = [],
      autocomplete = false,
      language,
      sameAs,
    } = options || {}

    // Get all places matching the name and coordinates from all providers
    const searchStart = Date.now()
    const found = await lookupPlacesByNameAndLocation(name, coordinates, {
      radius,
      sourceBlacklist,
      autocomplete,
      language,
    })
    const places = sameAs ? found.filter((candidate) => shouldMergePlaces(sameAs, candidate)) : found
    const searchTime = Date.now() - searchStart
    logger.debug(`[PERF] Multi-provider search: ${searchTime}ms (found ${places.length} places)`)

    if (places.length === 0) {
      logger.debug(`[PERF] Third party lookup (no results): ${Date.now() - startTime}ms`)
      return null
    }

    if (userId && places.length > 0) {
      const bookmarkStart = Date.now()
      // TODO: Where else do we need to add bookmark info?
      await addBookmarkInfo(places, userId)
      const bookmarkTime = Date.now() - bookmarkStart
      logger.debug(`[PERF] Third party bookmark info: ${bookmarkTime}ms`)
    }

    const totalTime = Date.now() - startTime
    logger.debug(`[PERF] Third party place lookup total: ${totalTime}ms`)

    return places[0] || null
  } catch (error) {
    logError(`[PERF] Error getting place by name and coordinates (${Date.now() - startTime}ms)`, error)
    return null
  }
}
