import { budgetedFetch } from '../core/upstream-budget'
import type {
  Integration,
  IntegrationConfig,
  PlaceInfoCapability,
  GeocodingCapability,
  IntegrationTestResult,
  SearchCapability,
} from '../../../types/integration.types'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../../types/integration.types'
import type { Place } from '../../../types/place.types'
import { GoogleAdapter } from './google-maps-adapter'
import { SOURCE } from '../../../constants/sources'
import { getLanguageCode } from '../../../lib/i18n/languages'
import { logError, logWarn, logger } from '../../../lib/logger'
import { IntegrationFailureError } from '../core/integration-failure'

// TODO: Use official Google client SDK for requests

export interface GoogleMapsConfig extends IntegrationConfig {
  apiKey: string
}

export class GoogleMapsIntegration implements Integration<GoogleMapsConfig> {
  private adapter = new GoogleAdapter()
  private config: GoogleMapsConfig = { apiKey: '' }
  private baseUrl = 'https://places.googleapis.com/v1'

  // Integration metadata
  readonly integrationId = IntegrationId.GOOGLE_MAPS

  // TODO: capabilityIds and capabilities are redundant, we should find a way to automatically generate the capability list
  readonly sources = [SOURCE.GOOGLE]
  readonly capabilityIds: IntegrationCapabilityId[] = [
    IntegrationCapabilityId.SEARCH,
    IntegrationCapabilityId.PLACE_INFO,
    IntegrationCapabilityId.GEOCODING,
  ]
  readonly capabilities = {
    search: {
      searchPlaces: this.searchPlaces.bind(this),
    } as SearchCapability,

    placeInfo: {
      getPlaceInfo: this.getPlaceInfo.bind(this),
    } as PlaceInfoCapability,

    geocoding: {
      geocode: this.geocode.bind(this),
      reverseGeocode: this.reverseGeocode.bind(this),
    } as GeocodingCapability,
  }

  // Integration interface methods
  async testConnection(
    config: GoogleMapsConfig,
  ): Promise<IntegrationTestResult> {
    if (!this.validateConfig(config)) {
      return {
        success: false,
        message: 'Invalid configuration: API Key is required',
      }
    }

    try {
      // Test a simple autocomplete request to validate the API key
      const url = `${this.baseUrl}/places:autocomplete`
      const requestBody = {
        input: 'test',
      }

      const response = await budgetedFetch(IntegrationId.GOOGLE_MAPS, url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-Goog-Api-Key': config.apiKey,
          'X-Goog-FieldMask': 'suggestions.placePrediction.placeId',
        },
        body: JSON.stringify(requestBody),
      })

      if (!response.ok) {
        throw new Error(`Google API error: ${response.status}`)
      }

      const data = await response.json()
      if (data.error) {
        return {
          success: false,
          message:
            data.error.message || 'Invalid API Key or insufficient permissions',
        }
      }

      return { success: true }
    } catch (error: any) {
      logError('Error testing Google Maps API', error)
      return {
        success: false,
        message: error.message || 'Failed to connect to Google Maps API',
      }
    }
  }

  initialize(config: GoogleMapsConfig): void {
    // Never log `config` — it contains the user's third-party API key.
    this.config = config
    if (config.apiKey) {
      this.adapter.setApiKey(config.apiKey)
    }
  }

  validateConfig(config: GoogleMapsConfig): boolean {
    return !!config.apiKey
  }

  /**
   * Get place details by place ID
   * @param placeId The Google Place ID
   * @param options Optional parameters including language
   * @returns Place details or null if not found
   */
  private async getPlaceInfo(
    placeId: string,
    options?: { language?: string },
  ): Promise<Place | null> {
    try {
      logger.debug({ placeId }, 'Fetching Google place details')
      const lang = options?.language ? getLanguageCode(options.language) : undefined
      const url = new URL(`${this.baseUrl}/places/${placeId}`)
      if (lang) url.searchParams.set('languageCode', lang)

      const fieldMask =
        'id,displayName,formattedAddress,addressComponents,internationalPhoneNumber,websiteUri,types,photos,rating,userRatingCount,googleMapsUri,priceLevel,businessStatus,editorialSummary,location,dineIn,takeout,delivery,curbsidePickup,servesBreakfast,servesLunch,servesDinner,servesBeer,servesVegetarianFood,servesCocktails,servesCoffee,outdoorSeating,liveMusic,goodForChildren,goodForGroups,restroom,regularOpeningHours,utcOffsetMinutes'

      logger.debug(
        { url: url.toString().replace(this.config.apiKey, '[API_KEY]') },
        'Google Place Details URL',
      )
      const response = await budgetedFetch(IntegrationId.GOOGLE_MAPS, url.toString(), {
        method: 'GET',
        headers: {
          'X-Goog-Api-Key': this.config.apiKey,
          'X-Goog-FieldMask': fieldMask,
        },
      })

      if (!response.ok) {
        logError(`Google Place Details HTTP error: ${response.status}`)
        if (response.status === 404) {
          logWarn(`Place not found: ${placeId}`)
          return null
        }
        throw new Error(`Google API error: ${response.status}`)
      }

      const data = await response.json()
      if (data.error) {
        logError('Google Place Details API error', data.error)
        return null
      }

      logger.debug(
        { placeId, hasLocation: !!data.location },
        'Google place details found',
      )
      return this.adapter.placeInfo.adaptPlaceDetails(data)
    } catch (error) {
      throw new IntegrationFailureError(IntegrationId.GOOGLE_MAPS, 'getPlaceInfo', error)
    }
  }

  /**
   * Geocode an address to coordinates
   * @param address The address to geocode
   * @param options Optional parameters including language
   * @returns Array of place results
   */
  private async geocode(
    address: string,
    _lat?: number,
    _lng?: number,
    options?: { language?: string },
  ): Promise<Place[]> {
    try {
      // Use the legacy Geocoding API as the new Places API doesn't have direct geocoding
      const url = `https://maps.googleapis.com/maps/api/geocode/json`
      const lang = options?.language ? getLanguageCode(options.language) : undefined
      const params: Record<string, string> = {
        address: address,
        key: this.config.apiKey,
      }
      if (lang) params.language = lang

      const queryString = new URLSearchParams(params).toString()
      const fullUrl = `${url}?${queryString}`

      const response = await budgetedFetch(IntegrationId.GOOGLE_MAPS, fullUrl)
      if (!response.ok) {
        throw new Error(`Google API error: ${response.status}`)
      }

      const data = await response.json()
      if (data.status !== 'OK' && data.status !== 'ZERO_RESULTS') {
        throw new Error(`Google API error: ${data.status}`)
      }

      return data.results.map((result: any) =>
        this.adapter.placeInfo.adaptPlaceDetails({
          id: result.place_id || '',
          displayName: { text: result.formatted_address || '' },
          formattedAddress: result.formatted_address || '',
          internationalPhoneNumber: '',
          websiteUri: '',
          types: result.types || [],
          photos: [],
          rating: 0,
          userRatingCount: 0,
          regularOpeningHours: undefined,
          editorialSummary: undefined,
          location: result.geometry?.location
            ? {
                latitude: result.geometry.location.lat,
                longitude: result.geometry.location.lng,
              }
            : undefined,
          googleMapsUri: '',
          priceLevel: '',
          businessStatus: '',
          dineIn: false,
          takeout: false,
          delivery: false,
          curbsidePickup: false,
          servesBreakfast: false,
          servesLunch: false,
          servesDinner: false,
          servesBeer: false,
          servesVegetarianFood: false,
          servesCocktails: false,
          servesCoffee: false,
          outdoorSeating: false,
          liveMusic: false,
          goodForChildren: false,
          goodForGroups: false,
          restroom: false,
          utcOffsetMinutes: 0,
        }),
      )
    } catch (error) {
      throw new IntegrationFailureError(IntegrationId.GOOGLE_MAPS, 'geocode', error)
    }
  }

  /**
   * Reverse geocode coordinates to places
   * @param lat Latitude
   * @param lng Longitude
   * @param options Optional parameters including language
   * @returns Array of place results
   */
  private async reverseGeocode(
    lat: number,
    lng: number,
    options?: { language?: string },
  ): Promise<Place[]> {
    try {
      // Use the legacy Geocoding API as the new Places API doesn't have direct reverse geocoding
      const url = `https://maps.googleapis.com/maps/api/geocode/json`
      const lang = options?.language ? getLanguageCode(options.language) : undefined
      const params: Record<string, string> = {
        latlng: `${lat},${lng}`,
        key: this.config.apiKey,
      }
      if (lang) params.language = lang

      const queryString = new URLSearchParams(params).toString()
      const fullUrl = `${url}?${queryString}`

      const response = await budgetedFetch(IntegrationId.GOOGLE_MAPS, fullUrl)
      if (!response.ok) {
        throw new Error(`Google API error: ${response.status}`)
      }

      const data = await response.json()
      if (data.status !== 'OK' && data.status !== 'ZERO_RESULTS') {
        throw new Error(`Google API error: ${data.status}`)
      }

      return data.results.map((result: any) =>
        this.adapter.placeInfo.adaptPlaceDetails({
          id: result.place_id || '',
          displayName: { text: result.formatted_address || '' },
          formattedAddress: result.formatted_address || '',
          internationalPhoneNumber: '',
          websiteUri: '',
          types: result.types || [],
          photos: [],
          rating: 0,
          userRatingCount: 0,
          regularOpeningHours: undefined,
          editorialSummary: undefined,
          location: result.geometry?.location
            ? {
                latitude: result.geometry.location.lat,
                longitude: result.geometry.location.lng,
              }
            : undefined,
          googleMapsUri: '',
          priceLevel: '',
          businessStatus: '',
          dineIn: false,
          takeout: false,
          delivery: false,
          curbsidePickup: false,
          servesBreakfast: false,
          servesLunch: false,
          servesDinner: false,
          servesBeer: false,
          servesVegetarianFood: false,
          servesCocktails: false,
          servesCoffee: false,
          outdoorSeating: false,
          liveMusic: false,
          goodForChildren: false,
          goodForGroups: false,
          restroom: false,
          utcOffsetMinutes: 0,
        }),
      )
    } catch (error) {
      throw new IntegrationFailureError(IntegrationId.GOOGLE_MAPS, 'reverseGeocode', error)
    }
  }

  /**
   * Search for places using Google Places API Text Search
   * @param query Search query string
   * @param lat Optional latitude for location bias
   * @param lng Optional longitude for location bias
   * @param options Optional search options
   * @returns Array of place results
   */
  private async searchPlaces(
    query: string,
    lat?: number,
    lng?: number,
    options?: {
      radius?: number
      limit?: number
      language?: string
    },
  ): Promise<Place[]> {
    if (!this.config.apiKey) {
      logError('Google Maps API key not configured')
      return []
    }

    try {
      logger.debug(`Searching Google Places for: "${query}"`)
      const lang = options?.language ? getLanguageCode(options.language) : undefined

      const url = `${this.baseUrl}/places:searchText`
      const requestBody: any = {
        textQuery: query,
        maxResultCount: options?.limit || 20,
        ...(lang && { languageCode: lang }),
      }

      // Add location bias if coordinates are provided
      if (lat && lng) {
        const radius = options?.radius || 50000 // Default 50km radius
        requestBody.locationBias = {
          circle: {
            center: {
              latitude: lat,
              longitude: lng,
            },
            radius: radius,
          },
        }
      }

      const fieldMask =
        'places.id,places.displayName,places.formattedAddress,places.internationalPhoneNumber,places.websiteUri,places.types,places.photos,places.rating,places.userRatingCount,places.googleMapsUri,places.priceLevel,places.businessStatus,places.editorialSummary,places.location,places.dineIn,places.takeout,places.delivery,places.curbsidePickup,places.servesBreakfast,places.servesLunch,places.servesDinner,places.servesBeer,places.servesVegetarianFood,places.servesCocktails,places.servesCoffee,places.outdoorSeating,places.liveMusic,places.goodForChildren,places.goodForGroups,places.restroom,places.regularOpeningHours,places.utcOffsetMinutes'

      logger.debug(
        { url: url.replace(this.config.apiKey, '[API_KEY]') },
        'Google Places Text Search URL',
      )

      const response = await budgetedFetch(IntegrationId.GOOGLE_MAPS, url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-Goog-Api-Key': this.config.apiKey,
          'X-Goog-FieldMask': fieldMask,
        },
        body: JSON.stringify(requestBody),
      })

      if (!response.ok) {
        logError(
          `Google Places Text Search HTTP error: ${response.status}`,
        )
        throw new Error(`Google API error: ${response.status}`)
      }

      const data = await response.json()
      if (data.error) {
        logError('Google Places Text Search API error', data.error)
        return []
      }

      if (!data.places || data.places.length === 0) {
        logger.debug({ query }, 'No Google places found for query')
        return []
      }

      logger.debug(`Found ${data.places.length} places for query: "${query}"`)

      // Convert results to Place objects using the adapter
      const places = data.places.map((result: any) =>
        this.adapter.placeInfo.adaptPlaceDetails(result),
      )

      return places
    } catch (error) {
      throw new IntegrationFailureError(IntegrationId.GOOGLE_MAPS, 'searchPlaces', error)
    }
  }
}
