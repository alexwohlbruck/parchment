import type { Place } from '../types/place.types'
import { DEFAULT_LANGUAGE, type Language } from '../lib/i18n/i18n.types'
import { getLanguageCode } from '../lib/i18n'
import { mergePlacesCollection, mergePlaces, shouldMergePlaces } from './merge.service'
import type { PlaceRelation } from '../types/place.types'
import { Source, SOURCE } from '../lib/constants'
import { findBookmarkByExternalIds } from './library/bookmarks.service'
import * as turf from '@turf/turf'
import { integrationManager } from './integrations'
import { IntegrationCapabilityId, IntegrationId } from '../types/integration.types'
import { getWebPlace } from './web-place.service'
import { listedWebPlace } from './web-place-listings.service'
import { FoursquareIntegration } from './integrations/foursquare-integration'
import { User } from '../schema/users.schema'
import { WikidataIntegration } from './integrations/wikidata-integration'
import { WikipediaIntegration } from './integrations/wikipedia-integration'
import { WikimediaIntegration } from './integrations/wikimedia-integration'
import { dedupeWikiPhotos } from './integrations/wiki-utils'
import { isTransitStop, extractAllOnestopIdsFromWikidata } from '../lib/transit-utils'
import { getPlaceOsmTags, isAreaPlace } from '../lib/place-tags'
import { reverseGeocode } from './geocoding.service'
import { isTappedPlace } from '../lib/tapped-place'
import { logError, logWarn, logger } from '../lib/logger'
import {
  clearedProviders,
  matchedProviderIds,
  planMatchUpdate,
  storedListingIds,
  type ProviderIds,
  type ProviderMatches,
} from '../lib/place/provider-matches'
import {
  applyProviderMatchUpdate,
  getProviderMatches,
  setProviderMatch,
} from './place/provider-matches.service'
import { venuesFromActions, venueUpserts, type VenueIds } from '../lib/place/booking-venues'

/** True for an aborted/cancelled request (axios CanceledError or DOM AbortError). */
function isAbortError(error: unknown): boolean {
  const code = (error as { code?: string })?.code
  const name = (error as { name?: string })?.name
  return code === 'ERR_CANCELED' || name === 'CanceledError' || name === 'AbortError'
}

/**
 * Check if a place is missing meaningful address data
 * For buildings/POIs, we want at least a street address
 */
function isMissingAddressData(place: Place): boolean {
  if (!place.address?.value) return true
  
  const addr = place.address.value
  
  // Check if we have street address - this is the most important component
  const hasStreet = !!addr.street1
  
  // If we don't have a street address, consider it missing
  // (even if we have city/country, that's not specific enough for a building)
  return !hasStreet
}

/**
 * Enrich a place with address data from reverse geocoding if address is missing
 */
async function enrichPlaceWithAddressData(place: Place): Promise<Place> {
  // Skip if we already have good address data
  if (!isMissingAddressData(place)) {
    logger.debug('Place already has address data, skipping address enrichment')
    return place
  }
  
  // Skip if we don't have coordinates
  if (!place.geometry.value.center) {
    logger.debug('Place has no coordinates, cannot enrich address')
    return place
  }
  
  const startTime = Date.now()
  logger.debug('Place missing address data, attempting reverse geocoding enrichment...')
  
  try {
    const { lat, lng } = place.geometry.value.center
    
    // Get geocoding integrations sorted by priority (Nominatim > Geoapify)
    const geocodingIntegrations = integrationManager.getConfiguredIntegrationsByCapability(
      IntegrationCapabilityId.GEOCODING
    )
    
    if (!geocodingIntegrations.length) {
      logger.debug('No geocoding integration available for address enrichment')
      return place
    }
    
    // Try each geocoding integration in priority order
    for (const integrationRecord of geocodingIntegrations) {
      const integration = integrationManager.getCachedIntegrationInstance(integrationRecord)
      
      if (!integration?.capabilities.geocoding) continue
      
      logger.debug(`Trying address enrichment with ${integrationRecord.integrationId}...`)
      
      try {
        const results = await integration.capabilities.geocoding.reverseGeocode(lat, lng)
        
        const geocoded = results?.[0]
        const geocodedAddress = geocoded?.address
        if (geocodedAddress?.value) {
          
          // Only use the address if it has meaningful data
          const addr = geocodedAddress.value
          if (addr.street1 || addr.locality) {
            logger.debug(`Successfully enriched address from ${integrationRecord.integrationId}`)
            place.address = geocodedAddress
            
            for (const source of geocoded.sources) {
              if (!place.sources.some((s) => s.id === source.id)) {
                place.sources.push(source)
              }
            }
            
            const enrichTime = Date.now() - startTime
            logger.debug(`[PERF] Address enrichment: ${enrichTime}ms`)
            return place
          }
        }
      } catch (error) {
        logError(`Error enriching address with ${integrationRecord.integrationId}`, error)
        // Continue to next integration
      }
    }
    
    logger.debug('No geocoding integration returned useful address data')
    return place
  } catch (error) {
    logError('Error during address enrichment', error)
    return place
  }
}

/**
 * Check if a place is a transit stop using both place type and OSM tags
 */
function isPlaceTransitStop(place: Place): boolean {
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
        return !integration?.sources?.some((source: Source) =>
          sourceBlacklist.includes(source),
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

    const results = (await Promise.all(searchPromises))
      .flat()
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

/**
 * Enrich a place with data from Wiki sources (Wikidata, Wikipedia, Wikimedia Commons)
 * This implements the dependency chain where Wikidata is fetched first, then Wikipedia and Wikimedia
 * 
 * @param place The place to enrich
 * @param language Optional language preference
 * @returns The enriched place or the original place if Wiki data is not available
 */
async function enrichPlaceWithWikiData(
  place: Place,
  language: Language = DEFAULT_LANGUAGE,
): Promise<Place> {
  const startTime = Date.now()
  logger.debug(`[PERF] Starting Wiki data enrichment`)

  // Wikidata sitelinks and Wikipedia hostnames are keyed by bare language code
  // (`eswiki`, `es.wikipedia.org`) — never the full tag. Passing `es-ES` through
  // yields `es-ESwiki`, which matches nothing, so enrichment silently returned
  // no summary for every language including `en-US`.
  const languageCode = getLanguageCode(language)
  
  try {
    const wikidataId = place.externalIds?.wikidata
    if (!wikidataId) {
      
      // For transit stops without Wikidata, mark as transit stop so the
      // widget system can fetch departures via Barrelman (using coordinates).
      // No need for Transitland onestop ID — Barrelman finds the nearest
      // GTFS stop spatially.
      if (isPlaceTransitStop(place) && place.geometry.value.center) {
        const center = place.geometry.value.center
        place.transit = {
          value: {
            name: place.name.value || undefined,
            lat: center.lat,
            lng: center.lng,
          },
          sourceId: 'barrelman',
          timestamp: new Date().toISOString(),
        }
      }
      
      logger.debug(`[PERF] Wiki data enrichment (no Wikidata ID): ${Date.now() - startTime}ms`)
      return place
    }

    // Get Wikidata integration
    const wikidataIntegrationRecord = integrationManager.getConfiguredIntegrationForSource(
      SOURCE.WIKIDATA,
      IntegrationCapabilityId.PLACE_INFO,
    )

    if (!wikidataIntegrationRecord) {
      logger.debug('Wikidata integration not configured, skipping Wiki enrichment')
      return place
    }

    const wikidataIntegration = integrationManager.getCachedIntegrationInstance(wikidataIntegrationRecord) as WikidataIntegration
    if (!wikidataIntegration) {
      logger.debug('Wikidata integration instance not found')
      return place
    }

    // Fetch Wikidata entity
    const wikidataFetchStart = Date.now()
    const wikidataEntity = await wikidataIntegration.getEntityData(wikidataId, languageCode)
    const wikidataFetchTime = Date.now() - wikidataFetchStart
    logger.debug(`[PERF] Wikidata entity fetch: ${wikidataFetchTime}ms`)
    
    if (!wikidataEntity) {
      logger.debug(`No Wikidata entity found for ID: ${wikidataId}`)
      logger.debug(`[PERF] Wiki data enrichment (no entity): ${Date.now() - startTime}ms`)
      return place
    }

    // Extract onestop IDs from Wikidata and add to transit data if this is a transit stop
    const allOnestopIds = extractAllOnestopIdsFromWikidata(wikidataEntity)
    
    if (allOnestopIds.length > 0 && isPlaceTransitStop(place)) {
      const timestamp = new Date().toISOString()
      
      logger.debug(`[Transit] Wikidata → Transitland mapping successful:`)
      logger.debug(`  - Wikidata ID: ${wikidataId}`)
      logger.debug(`  - Onestop IDs: ${allOnestopIds.join(', ')}`)
      logger.debug(`  - Source: Wikidata P11109 property`)
      allOnestopIds.forEach(id => {
        logger.debug(`  - Transitland URL: https://www.transit.land/stops/${id}`)
      })
      
      // Create or update transit info. Keep onestop IDs for Transitland
      // tile layer linking; add coordinates for Barrelman departure lookup.
      const center = place.geometry?.value?.center
      const transitInfo = {
        onestopId: allOnestopIds[0],
        onestopIds: allOnestopIds.length > 1 ? allOnestopIds : undefined,
        name: place.name.value || undefined,
        ...(center ? { lat: center.lat, lng: center.lng } : {}),
        ...place.transit?.value,
      }

      place.transit = {
        value: transitInfo,
        sourceId: SOURCE.WIKIDATA,
        timestamp,
      }

      if (allOnestopIds.length > 1) {
        logger.debug(`Linked transit hub to Transitland via Wikidata: ${allOnestopIds.join(', ')}`)
      } else {
        logger.debug(`Linked transit stop to Transitland via Wikidata: ${allOnestopIds[0]}`)
      }
    }

    // Get Wikidata place data and merge it
    const wikidataPlaceStart = Date.now()
    const wikidataPlace = await wikidataIntegration.capabilities.placeInfo?.getPlaceInfo(wikidataId)
    const wikidataPlaceTime = Date.now() - wikidataPlaceStart
    logger.debug(`[PERF] Wikidata place info fetch: ${wikidataPlaceTime}ms`)
    
    if (wikidataPlace) {
      const mergeStart = Date.now()
      place = mergePlaces(place, wikidataPlace)
      const mergeTime = Date.now() - mergeStart
      logger.debug(`[PERF] Wikidata place merge: ${mergeTime}ms`)
    }

    // Extract Wikipedia title from Wikidata entity
    const wikipediaTitle = wikidataIntegration.extractWikipediaTitle(wikidataEntity, languageCode)
    if (wikipediaTitle) {
      // Get Wikipedia integration
      const wikipediaIntegrationRecord = integrationManager.getConfiguredIntegrationForSource(
        SOURCE.WIKIPEDIA,
        IntegrationCapabilityId.PLACE_INFO,
      )

      if (wikipediaIntegrationRecord) {
        const wikipediaIntegration = integrationManager.getCachedIntegrationInstance(wikipediaIntegrationRecord) as WikipediaIntegration
        if (wikipediaIntegration) {
          // Fetch Wikipedia data
          const wikipediaStart = Date.now()
          const wikipediaPlace = await wikipediaIntegration.capabilities.placeInfo?.getPlaceInfo(`${languageCode}:${wikipediaTitle}`)
          const wikipediaTime = Date.now() - wikipediaStart
          logger.debug(`[PERF] Wikipedia fetch: ${wikipediaTime}ms`)
          
          if (wikipediaPlace) {
            const mergeStart = Date.now()
            place = mergePlaces(place, wikipediaPlace)
            const mergeTime = Date.now() - mergeStart
            logger.debug(`[PERF] Wikipedia merge: ${mergeTime}ms`)
          }
        }
      }
    }

    // Extract Wikimedia Commons category from Wikidata entity
    const commonsCategory = wikidataIntegration.extractCommonsCategory(wikidataEntity)
    const commonsGallery = wikidataIntegration.extractCommonsGallery(wikidataEntity)

    if (commonsCategory || commonsGallery) {
      // Get Wikimedia integration
      const wikimediaIntegrationRecord = integrationManager.getConfiguredIntegrationForSource(
        SOURCE.WIKIMEDIA,
        IntegrationCapabilityId.PLACE_INFO,
      )

      if (wikimediaIntegrationRecord) {
        const wikimediaIntegration = integrationManager.getCachedIntegrationInstance(wikimediaIntegrationRecord) as WikimediaIntegration
        if (wikimediaIntegration) {
          try {
            // Determine the ID format based on what we have
            const wikimediaId = commonsCategory 
              ? `category:${commonsCategory}`
              : `gallery:${commonsGallery}`

            // Fetch place info (which includes images) from Commons
            const wikimediaStart = Date.now()
            const wikimediaPlace = await wikimediaIntegration.capabilities.placeInfo?.getPlaceInfo(wikimediaId)
            const wikimediaTime = Date.now() - wikimediaStart
            logger.debug(`[PERF] Wikimedia fetch: ${wikimediaTime}ms`)

            if (wikimediaPlace && wikimediaPlace.photos.length > 0) {
              // Update photo priorities before merging
              const existingPhotoCount = place.photos.length
              wikimediaPlace.photos = wikimediaPlace.photos.map((photo, index) => ({
                ...photo,
                value: {
                  ...photo.value,
                  isPrimary: index === 0 && existingPhotoCount === 0, // First image is primary if no existing photos
                },
              }))

              // Properly merge the Wikimedia place to ensure sources are included
              place = mergePlaces(place, wikimediaPlace)
            }
          } catch (error) {
            logWarn('Error fetching Wikimedia Commons images', error)
          }
        }
      } else {
        // Fallback: Wikimedia not configured; use a temporary instance to fetch multiple images
        try {
          const temp = new WikimediaIntegration()
          temp.initialize({} as any)

          const limit = 8
          let images: any[] = []
          if (commonsCategory) {
            images = await (temp as any).getImagesByCategory(commonsCategory, limit)
          } else if (commonsGallery) {
            images = await (temp as any).getImagesByGallery(commonsGallery, limit)
          }

          if (images && images.length > 0) {
            const existingPhotoCount = place.photos.length
            const timestamp = new Date().toISOString()

            const wikimediaPhotos = images.map((img: any, index: number) => ({
              value: {
                ...img,
                isPrimary: index === 0 && existingPhotoCount === 0,
              },
              sourceId: SOURCE.WIKIMEDIA,
              timestamp,
            }))

            place.photos.push(...wikimediaPhotos)

            const sourceUrl = commonsCategory
              ? `https://commons.wikimedia.org/wiki/Category:${encodeURIComponent(commonsCategory)}`
              : `https://commons.wikimedia.org/wiki/${encodeURIComponent(commonsGallery || '')}`

            const hasWikimediaSource = place.sources.some((s) => s.id === SOURCE.WIKIMEDIA)
            if (!hasWikimediaSource) {
              place.sources.push({ id: SOURCE.WIKIMEDIA, name: 'Wikimedia Commons', url: sourceUrl })
            }
          }
        } catch (fallbackErr) {
          logWarn('Wikimedia Commons fallback failed', fallbackErr)
        }
      }
    }

    // Final safety net: dedupe photos after all wiki enrichment
    dedupeWikiPhotos(place)

    return place
  } catch (error) {
    logError('Error enriching place with Wiki data', error)
    return place // Return original place if enrichment fails
  }
}

/**
 * Enrich a place with Foursquare Premium data (photos, hours, ratings).
 *
 * Finds the place's Foursquare twin — reusing an `fsq_place_id` already
 * attached during the search blend, or otherwise resolving one via the Place
 * Match endpoint (a single best id + confidence) — then fetches full Premium
 * details and merges them under Foursquare attribution. The matched id is
 * carried on `externalIds`, from where the caller persists it.
 *
 * Premium-gated and Foursquare-optional: a no-op unless the caller has premium
 * data access and Foursquare is configured.
 */
async function enrichPlaceWithFoursquareData(
  place: Place,
  options?: { premiumData?: boolean; language?: Language; signal?: AbortSignal },
): Promise<Place> {
  const { premiumData = false, language, signal } = options || {}
  if (!premiumData) return place

  try {
    const fsqRecord = integrationManager
      .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.PLACE_INFO)
      .find((record) => record.integrationId === IntegrationId.FOURSQUARE)
    if (!fsqRecord) return place // Foursquare not configured

    const fsq = integrationManager.getCachedIntegrationInstance(fsqRecord) as
      | FoursquareIntegration
      | undefined
    if (!fsq) return place

    // Prefer an id already matched during the search blend; otherwise match by
    // name + location via the Place Match endpoint.
    let fsqPlaceId = place.externalIds?.[SOURCE.FOURSQUARE]

    if (!fsqPlaceId) {
      const name = place.name?.value
      const addr = place.address?.value
      if (!name || !addr) return place

      // Place Match needs street address + city + country code; without them
      // we can't confidently match, so enrichment is skipped for this place.
      const match = await fsq.matchPlace(
        name,
        {
          address: addr.street1 || addr.formatted,
          city: addr.locality,
          cc: addr.countryCode,
        },
        { signal },
      )
      if (!match) return place
      fsqPlaceId = match.fsqPlaceId
    }

    const fsqPlace = await fsq.capabilities.placeInfo?.getPlaceInfo(fsqPlaceId, {
      language,
    })
    if (!fsqPlace) return place

    return mergePlaces(place, fsqPlace)
  } catch (error) {
    if (isAbortError(error)) return place
    logError('Error enriching place with Foursquare data', error)
    return place
  }
}

async function loadProviderMatches(source: Source, id: string): Promise<ProviderMatches> {
  try {
    return await getProviderMatches(source, id)
  } catch (error) {
    logError('Error loading stored provider matches', error)
    return {}
  }
}

/**
 * Fetches each stored match directly. A provider that no longer returns the
 * place marks its id stale; an unconfigured provider is left alone.
 */
async function resolveStoredMatches(
  stored: ProviderIds,
  language: Language,
): Promise<{ places: Place[]; stale: Source[] }> {
  const entries = (Object.entries(stored) as [Source, string][]).filter(([provider]) =>
    integrationManager.getConfiguredIntegrationForSource(
      provider,
      IntegrationCapabilityId.PLACE_INFO,
    ),
  )
  const results = await Promise.all(
    entries.map(([provider, providerId]) => lookupPlaceById(provider, providerId, { language })),
  )
  const places: Place[] = []
  const stale: Source[] = []
  results.forEach((result, i) => {
    if (result) places.push(result)
    else stale.push(entries[i][0])
  })
  return { places, stale }
}

async function saveProviderMatches(
  source: Source,
  id: string,
  stored: ProviderMatches,
  found: ProviderIds,
  stale: Source[],
): Promise<void> {
  try {
    await applyProviderMatchUpdate(source, id, planMatchUpdate(stored, found, stale))
  } catch (error) {
    logError('Error saving provider matches', error)
  }
}

/** Booking-site venues a place's reservation links point at, stored so free lookups link straight to them. They rank below tags and Wikidata, so they only fill empty sites. */
async function saveBookingVenues(source: Source, id: string, stored: ProviderMatches, found: VenueIds): Promise<void> {
  try {
    await Promise.all(
      Object.entries(venueUpserts(stored, found, { replace: false })).map(([provider, providerPlaceId]) =>
        setProviderMatch(source, id, provider, { providerPlaceId, confirmed: false }),
      ),
    )
  } catch (error) {
    logError('Error saving booking venues', error)
  }
}

/**
 * Attaches reviews from every configured review source, matched by the place's
 * name and location. These sources are free, so unlike Foursquare this is not
 * premium-gated.
 */
async function enrichPlaceWithReviews(place: Place): Promise<Place> {
  const name = place.name?.value
  const center = place.geometry?.value?.center
  if (!name || !center) return place

  const records = integrationManager.getConfiguredIntegrationsByCapability(
    IntegrationCapabilityId.REVIEWS,
  )
  const results = await Promise.all(
    records.map(async (record) => {
      try {
        const integration = integrationManager.getCachedIntegrationInstance(record)
        return (
          (await integration?.capabilities.reviews?.getReviews({
            name,
            lat: center.lat,
            lng: center.lng,
          })) ?? null
        )
      } catch (error) {
        if (!isAbortError(error)) {
          logError(`Error fetching reviews from ${record.integrationId}`, error)
        }
        return null
      }
    }),
  )

  for (const result of results) {
    if (!result) continue
    place.reviews = [...(place.reviews ?? []), ...result.reviews]
    if (result.ratings) place.ratings = result.ratings
    place.sources = [...place.sources, result.source]
  }
  return place
}

/**
 * Look up a place by ID and enrich it with data from other sources
 *
 * @param source The source ID (e.g., SOURCE.GOOGLE, SOURCE.OSM)
 * @param id The ID for the place in that source
 * @param options Optional parameters including userId and language
 * @returns A merged Place object with consolidated data from multiple sources
 */
export async function lookupEnrichedPlaceById(
  source: Source,
  id: string,
  options?: {
    userId?: User['id']
    language?: Language
    /** When true, enrich with third-party data providers (Google Places, etc.) */
    premiumData?: boolean
  },
): Promise<Place | null> {
  const startTime = Date.now()
  logger.debug(`[PERF] Starting enriched place lookup: source=${source}, id=${id}`)

  try {
    const { userId, language = DEFAULT_LANGUAGE, premiumData = false } = options || {}

    // Step 1: Get base place data
    const step1Start = Date.now()
    let place = await lookupPlaceById(source, id, { language })
    const step1Time = Date.now() - step1Start
    logger.debug(`[PERF] Step 1 - Base place lookup: ${step1Time}ms`)
    
    if (!place) {
      logger.debug(`[PERF] Total time (no place found): ${Date.now() - startTime}ms`)
      return null
    }

    // Step 2: Look up from other sources and merge (premium only)
    // Transit stops keep their authoritative transit data; areas have no business data to find
    const businessData = premiumData && !isAreaPlace(place)
    const skipThirdPartySearch = !businessData || (isPlaceTransitStop(place) && source === SOURCE.TRANSITLAND)

    const baseIds = { ...place.externalIds }
    const storedMatches = businessData ? await loadProviderMatches(source, id) : {}
    const cleared = clearedProviders(storedMatches) as Source[]
    let staleMatches: Source[] = []

    if (place.name?.value && place.geometry.value.center && !skipThirdPartySearch) {
      const step2Start = Date.now()
      const { lat, lng } = place.geometry.value.center

      const stored = await resolveStoredMatches(storedListingIds(storedMatches), language)
      staleMatches = stored.stale
      const thirdPartyPlaces = stored.places

      if (!thirdPartyPlaces.length || staleMatches.length) {
        const searched = await lookupPlaceByNameAndLocation(
          place.name.value,
          { lat, lng },
          {
            radius: 500,
            sourceBlacklist: [source, ...cleared],
            language,
            sameAs: place,
          },
        )
        if (searched) thirdPartyPlaces.push(searched)
      }
      const step2Time = Date.now() - step2Start
      logger.debug(`[PERF] Step 2 - Third party place lookup: ${step2Time}ms`)

      if (thirdPartyPlaces.length) {
        const mergeStart = Date.now()
        place = mergePlaces(place, ...thirdPartyPlaces)
        const mergeTime = Date.now() - mergeStart
        logger.debug(`[PERF] Step 2b - Place merge: ${mergeTime}ms`)
      }
    } else if (skipThirdPartySearch) {
      logger.debug(`[PERF] Step 2 - Skipped third party search`)
    }

    // Step 3 & 4: Enrich with Wiki data and address data in parallel
    // Transit departure data is now fetched separately via the widget system
    // Clone the place object for each enrichment to avoid race conditions
    const enrichmentStart = Date.now()
    const [
      wikiEnrichedPlace,
      addressEnrichedPlace,
      foursquareEnrichedPlace,
      reviewsEnrichedPlace,
    ] = await Promise.all([
      enrichPlaceWithWikiData(JSON.parse(JSON.stringify(place)), language),
      enrichPlaceWithAddressData(JSON.parse(JSON.stringify(place))),
      enrichPlaceWithFoursquareData(JSON.parse(JSON.stringify(place)), {
        premiumData: businessData && !cleared.includes(SOURCE.FOURSQUARE),
        language,
      }),
      enrichPlaceWithReviews(JSON.parse(JSON.stringify(place))),
    ])

    // Merge the results (wiki data takes precedence for conflicts; Foursquare
    // fills photos/hours/ratings that base + wiki + address lack)
    place = mergePlaces(
      wikiEnrichedPlace,
      addressEnrichedPlace,
      foursquareEnrichedPlace,
      reviewsEnrichedPlace,
    )
    const enrichmentTime = Date.now() - enrichmentStart
    logger.debug(`[PERF] Step 3-4 - Parallel enrichment (Wiki + Address): ${enrichmentTime}ms`)

    if (businessData) {
      await Promise.all([
        saveProviderMatches(
          source,
          id,
          storedMatches,
          matchedProviderIds(source, baseIds, place.externalIds),
          staleMatches,
        ),
        saveBookingVenues(source, id, storedMatches, venuesFromActions(place.placeActions?.value)),
      ])
    }

    // Step 5: Resolve timezone from coordinates
    if (place.geometry?.value?.center) {
      const { getTimezone } = await import('../lib/timezone')
      place.timezone = getTimezone(
        place.geometry.value.center.lat,
        place.geometry.value.center.lng,
      ) ?? undefined
    }

    // Step 6: Resolve nearby categories first, then widget descriptors
    // (widget descriptors depend on nearbyCategories being populated)
    const { resolveWidgetDescriptors } = await import('./widget.service')
    const { resolveNearbyCategories } = await import('../lib/nearby-categories')
    place.nearbyCategories = resolveNearbyCategories(place)

    // Brand this place belongs to (from brand / brand:wikidata tags), enriched
    // with its total location count from the brand catalog for the chip.
    const { resolveBrand } = await import('../lib/brand')
    place.brand = resolveBrand(place)
    if (place.brand) {
      const { getBrandMeta } = await import('./brand.service')
      const summary = await getBrandMeta(place.brand.brandKey)
      if (summary) {
        place.brand.locationCount = summary.locationCount
        if (summary.category) place.brand.category = summary.category
        if (summary.name) place.brand.name = summary.name
        if (summary.logoUrl) {
          place.brand.logoUrl = summary.logoUrl
          // Surface the brand logo on the place header via the existing isLogo
          // photo slot, unless the place already has a logo photo.
          const hasLogo = place.photos?.some((p) => p.value?.isLogo)
          if (!hasLogo) {
            const ts = new Date().toISOString()
            ;(place.photos ||= []).push({
              value: { url: summary.logoUrl, sourceId: SOURCE.WIKIDATA, isLogo: true },
              sourceId: SOURCE.WIKIDATA,
              timestamp: ts,
            })
          }
        }
      }
    }

    place.widgets = resolveWidgetDescriptors(place, language)

    // Step 7: Add bookmark information if user ID is provided
    if (userId && place) {
      const step7Start = Date.now()
      const bookmarkInfo = await findBookmarkByExternalIds(
        place.externalIds,
        userId,
      )
      if (bookmarkInfo) {
        place.bookmark = bookmarkInfo.bookmark
        place.collectionIds = bookmarkInfo.collectionIds
      }
      const step7Time = Date.now() - step7Start
      logger.debug(`[PERF] Step 7 - Bookmark info: ${step7Time}ms`)
    }

    const totalTime = Date.now() - startTime
    logger.debug(`[PERF] Total enriched place lookup time: ${totalTime}ms`)

    return place
  } catch (error) {
    const totalTime = Date.now() - startTime
    logError(
      `[PERF] Error looking up and merging place data (${source}/${id}) after ${totalTime}ms`,
      error,
    )
    return null
  }
}

/**
 * Look up and enrich a place by coordinates using reverse geocoding
 * @param lat Latitude
 * @param lng Longitude
 * @param options Optional parameters for user context and search radius
 * @returns Enriched place or null if not found
 */
export async function lookupEnrichedPlaceByCoordinates(
  lat: number,
  lng: number,
  options?: {
    userId?: User['id']
    radius?: number
    language?: Language
    addressOnly?: boolean
    premiumData?: boolean
  },
): Promise<Place | null> {
  const startTime = Date.now()
  logger.debug(`[PERF] Starting coordinate-based place lookup: lat=${lat}, lng=${lng}`)

  try {
    const { userId, radius = 50, language = DEFAULT_LANGUAGE, addressOnly = false, premiumData = false } = options || {}

    // Step 1: Reverse geocode to find place at coordinates. Walks the geocoding
    // integrations by priority (Barrelman first), so a provider with no
    // coverage at this coordinate falls through to the next.
    const step1Start = Date.now()
    const { results, integrationId } = await reverseGeocode(lat, lng)
    const step1Time = Date.now() - step1Start
    logger.debug(`[PERF] Step 1 - Reverse geocoding: ${step1Time}ms`)

    if (!integrationId) {
      logError('No geocoding integration available')
      return null
    }

    if (!results?.[0]) {
      logger.debug(`[PERF] Total time (no results): ${Date.now() - startTime}ms`)
      return null
    }
    
    let place = results[0]

    // addressOnly mode: unless the tap landed on a place, skip full enrichment and
    // title the coordinates, with the geocoded address as supplemental info
    if (addressOnly && !isTappedPlace(place, lat, lng)) {
      place.geometry = {
        ...place.geometry,
        value: {
          type: 'point',
          center: { lat, lng },
        },
      }
      place.id = `coords/${lat}/${lng}`
      place.externalIds = { coords: `${lat}/${lng}` }
      place.name = { value: `${parseFloat(lat.toFixed(5))}, ${parseFloat(lng.toFixed(5))}`, sourceId: 'geocoding', timestamp: new Date().toISOString() }
      place.description = null
      place.placeType = { value: 'Coordinates', sourceId: 'geocoding', timestamp: new Date().toISOString() }
      place.icon = { category: 'default', icon: 'Crosshair', iconPack: 'lucide' }
      place.photos = []
      place.contactInfo = { phone: null, email: null, website: null, socials: {} }
      place.openingHours = null
      place.ratings = undefined
      place.transit = null
      place.relations = null
      place.amenities = {}
      place.sources = []

      const { getTimezone } = await import('../lib/timezone')
      place.timezone = getTimezone(lat, lng) ?? undefined

      const { resolveWidgetDescriptors } = await import('./widget.service')
      place.widgets = resolveWidgetDescriptors(place, language)

      if (userId) {
        const bookmarkInfo = await findBookmarkByExternalIds(place.externalIds, userId)
        if (bookmarkInfo) {
          place.bookmark = bookmarkInfo.bookmark
          place.collectionIds = bookmarkInfo.collectionIds
        }
      }

      const totalTime = Date.now() - startTime
      logger.debug(`[PERF] Total coordinate lookup time (address-only): ${totalTime}ms`)
      return place
    }

    // Step 2: If we found a place with a name or ID, try to get full enriched details
    // This handles clicking near a POI - we want the full POI details, not just address

    // First, check if we have an OSM ID - if so, use the full enrichment pipeline
    const osmId = place.externalIds?.[SOURCE.OSM]
    if (osmId) {
      logger.debug(`Found OSM ID: ${osmId}, using full enrichment pipeline...`)
      
      const step2Start = Date.now()
      const enrichedPlace = await lookupEnrichedPlaceById(SOURCE.OSM, osmId, { userId, language, premiumData })
      const step2Time = Date.now() - step2Start
      logger.debug(`[PERF] Step 2 - Full enrichment by OSM ID: ${step2Time}ms`)
      
      if (enrichedPlace) {
        // Override the coordinates with the exact clicked coordinates
        // This ensures the marker stays where the user clicked
        enrichedPlace.geometry = {
          ...enrichedPlace.geometry,
          value: {
            ...enrichedPlace.geometry.value,
            center: { lat, lng },
          },
        }
        
        const totalTime = Date.now() - startTime
        logger.debug(`[PERF] Total coordinate lookup time (with OSM enrichment): ${totalTime}ms`)
        return enrichedPlace
      }
    }
    
    // Second, check if we have a Geoapify place ID
    // Fetch it to extract the OSM ID, then use OSM for full enrichment
    const geoapifyPlaceId = place.externalIds?.[SOURCE.GEOAPIFY]
    if (!osmId && geoapifyPlaceId) {
      logger.debug(`Found Geoapify place ID: ${geoapifyPlaceId}, extracting OSM ID...`)
      
      const step2Start = Date.now()
      
      // Fetch from Geoapify to get OSM ID
      const { IntegrationId, IntegrationCapabilityId } = await import('../types/integration.enums.js')
      const geoapifyRecords = integrationManager
        .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.PLACE_INFO)
        .filter((int) => int.integrationId === IntegrationId.GEOAPIFY)
      
      if (geoapifyRecords.length) {
        const geoapifyIntegration = integrationManager.getCachedIntegrationInstance(geoapifyRecords[0])
        
        if (geoapifyIntegration?.capabilities.placeInfo) {
          try {
            const geoapifyPlace = await geoapifyIntegration.capabilities.placeInfo.getPlaceInfo(geoapifyPlaceId)
            const extractedOsmId = geoapifyPlace?.externalIds?.[SOURCE.OSM]
            
            if (extractedOsmId) {
              logger.debug(`Extracted OSM ID from Geoapify: ${extractedOsmId}, using full OSM enrichment...`)
              const enrichedPlace = await lookupEnrichedPlaceById(SOURCE.OSM, extractedOsmId, { userId, language, premiumData })
              const step2Time = Date.now() - step2Start
              logger.debug(`[PERF] Step 2 - Full enrichment via Geoapify→OSM: ${step2Time}ms`)
              
              if (enrichedPlace) {
                // Override the coordinates with the exact clicked coordinates
                enrichedPlace.geometry = {
                  ...enrichedPlace.geometry,
                  value: {
                    ...enrichedPlace.geometry.value,
                    center: { lat, lng },
                  },
                }
                
                const totalTime = Date.now() - startTime
                logger.debug(`[PERF] Total coordinate lookup time (with Geoapify→OSM enrichment): ${totalTime}ms`)
                return enrichedPlace
              }
            }
          } catch (error) {
            logError('Error fetching Geoapify place for OSM ID extraction', error)
          }
        }
      }
      
      const step2Time = Date.now() - step2Start
      logger.debug(`[PERF] Step 2 - Geoapify place lookup (no OSM ID found): ${step2Time}ms`)
    }
    
    // If no OSM ID but we have a name, try name+location search
    if (place.name?.value && place.geometry.value.center) {
      logger.debug(`Found place with name: ${place.name.value}, searching for full details...`)
      
      const step2Start = Date.now()
      const fullPlace = await lookupPlaceByNameAndLocation(
        place.name.value,
        place.geometry.value.center,
        {
          userId,
          radius: 50, // Search within 50m
          language,
        }
      )
      const step2Time = Date.now() - step2Start
      logger.debug(`[PERF] Step 2 - Name+location search: ${step2Time}ms`)
      
      if (fullPlace) {
        // Override the coordinates with the exact clicked coordinates
        // This ensures the marker stays where the user clicked
        fullPlace.geometry = {
          ...fullPlace.geometry,
          value: {
            ...fullPlace.geometry.value,
            center: { lat, lng },
          },
        }
        
        const totalTime = Date.now() - startTime
        logger.debug(`[PERF] Total coordinate lookup time (with name search): ${totalTime}ms`)
        return fullPlace
      }
    }
    
    // Step 3: No place found or no name - return address-only data
    logger.debug(`No place found, returning address-only data`)
    
    // Override geocoded coordinates with the exact clicked coordinates
    place.geometry = {
      ...place.geometry,
      value: {
        ...place.geometry.value,
        center: { lat, lng },
      },
    }
    
    // Strip POI data for address-only results
    place.id = `coords/${lat}/${lng}`
    place.externalIds = {}
    place.name = { value: null, sourceId: 'geocoding', timestamp: new Date().toISOString() }
    place.description = null
    place.placeType = { value: 'address', sourceId: 'geocoding', timestamp: new Date().toISOString() }
    place.photos = []
    place.contactInfo = {
      phone: null,
      email: null,
      website: null,
      socials: {},
    }
    place.openingHours = null
    place.ratings = undefined
    place.transit = null
    place.relations = null
    place.amenities = {}
    
    // Note: No enrichment for address-only results since we've stripped all IDs and data

    const totalTime = Date.now() - startTime
    logger.debug(`[PERF] Total coordinate lookup time (basic enrichment): ${totalTime}ms`)

    return place
  } catch (error) {
    const totalTime = Date.now() - startTime
    logError(
      `[PERF] Error looking up place by coordinates (${lat},${lng}) after ${totalTime}ms`,
      error,
    )
    return null
  }
}
