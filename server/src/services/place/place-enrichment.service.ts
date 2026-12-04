import type { Place } from '../../types/place.types'
import { DEFAULT_LANGUAGE, type Language } from '../../lib/i18n/i18n.types'
import { mergePlaces } from '../../lib/place/place-merge'
import { Source, SOURCE } from '../../constants/sources'
import { findBookmarkByExternalIds } from '../library/bookmarks.service'
import { integrationManager } from '../integrations'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../types/integration.types'
import {
  FoursquareIntegration,
} from '../integrations/foursquare/foursquare-integration'
import { User } from '../../schema/users.schema'
import { isAreaPlace } from '../../lib/place/place-tags'
import { logError, logger } from '../../lib/logger'
import {
  clearedProviders,
  matchedProviderIds,
  planMatchUpdate,
  storedListingIds,
  type ProviderIds,
  type ProviderMatches,
} from '../../lib/place/booking/provider-matches'
import {
  applyProviderMatchUpdate,
  getProviderMatches,
  setProviderMatch,
} from './provider-matches.service'
import {
  venuesFromActions,
  venueUpserts,
  type VenueIds,
} from '../../lib/place/booking/booking-venues'
import {
  isAbortError,
  isPlaceTransitStop,
  lookupPlaceById,
  lookupPlaceByNameAndLocation,
} from './place-lookup.service'
import { enrichPlaceWithWikiData } from './wiki-enrichment.service'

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
    const [wikiEnrichedPlace, addressEnrichedPlace, foursquareEnrichedPlace] = await Promise.all([
      enrichPlaceWithWikiData(JSON.parse(JSON.stringify(place)), language),
      enrichPlaceWithAddressData(JSON.parse(JSON.stringify(place))),
      enrichPlaceWithFoursquareData(JSON.parse(JSON.stringify(place)), {
        premiumData: businessData && !cleared.includes(SOURCE.FOURSQUARE),
        language,
      }),
    ])

    // Merge the results (wiki data takes precedence for conflicts; Foursquare
    // fills photos/hours/ratings that base + wiki + address lack)
    place = mergePlaces(wikiEnrichedPlace, addressEnrichedPlace, foursquareEnrichedPlace)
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
      const { getTimezone } = await import('../../lib/timezone')
      place.timezone = getTimezone(
        place.geometry.value.center.lat,
        place.geometry.value.center.lng,
      ) ?? undefined
    }

    // Step 6: Resolve nearby categories first, then widget descriptors
    // (widget descriptors depend on nearbyCategories being populated)
    const { resolveWidgetDescriptors } = await import('../../lib/place/widget-descriptors')
    const { resolveNearbyCategories } = await import('../../lib/category/nearby-categories')
    const { categoryService } = await import('../search/category.service')
    place.nearbyCategories = resolveNearbyCategories(place, (presetId) => categoryService.getCategoryById(presetId))

    // Brand this place belongs to (from brand / brand:wikidata tags), enriched
    // with its total location count from the brand catalog for the chip.
    const { resolveBrand } = await import('../../lib/place/brand')
    place.brand = resolveBrand(place)
    if (place.brand) {
      const { getBrandMeta } = await import('../search/brand.service')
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
