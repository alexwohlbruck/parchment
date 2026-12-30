import type { Place } from '../../types/place.types'
import { DEFAULT_LANGUAGE, type Language } from '../../lib/i18n/i18n.types'
import { SOURCE } from '../../constants/sources'
import { findBookmarkByExternalIds } from '../library/bookmarks.service'
import { integrationManager } from '../integrations'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../types/integration.types'
import { User } from '../../schema/users.schema'
import { reverseGeocode } from '../search/geocoding.service'
import { isTappedPlace } from '../../lib/place/tapped-place'
import { logError, logger } from '../../lib/logger'
import { lookupEnrichedPlaceById } from './place-enrichment.service'
import { lookupPlaceByNameAndLocation } from './place-lookup.service'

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
    /** Only a place whose area holds the point counts; nearby points give the address. */
    inside?: boolean
    premiumData?: boolean
  },
): Promise<Place | null> {
  const startTime = Date.now()
  logger.debug(`[PERF] Starting coordinate-based place lookup: lat=${lat}, lng=${lng}`)

  try {
    const { userId, language = DEFAULT_LANGUAGE, addressOnly = false, inside = false, premiumData = false } = options || {}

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
    if (addressOnly && !isTappedPlace(place, lat, lng, inside)) {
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

      const { getTimezone } = await import('../../lib/timezone')
      place.timezone = getTimezone(lat, lng) ?? undefined

      const { resolveWidgetDescriptors } = await import('../../lib/place/widget-descriptors')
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
