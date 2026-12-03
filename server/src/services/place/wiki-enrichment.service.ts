import type { Place } from '../../types/place.types'
import { DEFAULT_LANGUAGE, type Language } from '../../lib/i18n/i18n.types'
import { getLanguageCode } from '../../lib/i18n/languages'
import { mergePlaces } from '../../lib/place/place-merge'
import { Source, SOURCE } from '../../constants/sources'
import { integrationManager } from '../integrations'
import { IntegrationCapabilityId } from '../../types/integration.types'
import {
  WikidataIntegration,
} from '../integrations/wikidata/wikidata-integration'
import {
  WikipediaIntegration,
} from '../integrations/wikipedia/wikipedia-integration'
import {
  WikimediaIntegration,
} from '../integrations/wikimedia/wikimedia-integration'
import { dedupeWikiPhotos } from './wiki-photos'
import {
  extractAllOnestopIdsFromWikidata,
} from '../../lib/transit/wikidata-onestop'
import { logError, logWarn, logger } from '../../lib/logger'
import { isPlaceTransitStop } from './place-lookup.service'

/**
 * Enrich a place with data from Wiki sources (Wikidata, Wikipedia, Wikimedia Commons)
 * This implements the dependency chain where Wikidata is fetched first, then Wikipedia and Wikimedia
 * 
 * @param place The place to enrich
 * @param language Optional language preference
 * @returns The enriched place or the original place if Wiki data is not available
 */
export async function enrichPlaceWithWikiData(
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
