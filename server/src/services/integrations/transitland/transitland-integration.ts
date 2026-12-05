import { budgetedFetch } from '../core/upstream-budget'
import {
  IntegrationConfig,
  IntegrationTestResult,
  IntegrationCapabilityId,
  IntegrationId,
  Integration,
  PlaceInfoCapability,
} from '../../../types/integration.types'
import { Place } from '../../../types/place.types'
import { SOURCE } from '../../../constants/sources'
import { logError, logger } from '../../../lib/logger'
import type { Language } from '../../../lib/i18n/languages'
import { IntegrationFailureError } from '../core/integration-failure'

const TRANSITLAND_API_BASE_URL = 'https://transit.land/api/v2/rest'

export interface TransitlandConfig extends IntegrationConfig {
  apiKey: string
}

export class TransitlandIntegration implements Integration<TransitlandConfig> {
  private initialized = false

  readonly integrationId = IntegrationId.TRANSITLAND
  readonly capabilityIds: IntegrationCapabilityId[] = [
    IntegrationCapabilityId.MAP_LAYER,
    IntegrationCapabilityId.PLACE_INFO,
  ]
  readonly capabilities = {
    placeInfo: {
      getPlaceInfo: this.getPlaceInfo.bind(this),
    } as PlaceInfoCapability,
  }
  readonly sources = [SOURCE.TRANSITLAND]

  protected config: TransitlandConfig = {
    apiKey: '',
  }

  initialize(config: TransitlandConfig): void {
    if (!this.validateConfig(config)) {
      throw new Error('Invalid configuration: API key is required')
    }

    this.config = {
      apiKey: config.apiKey,
    }

    this.initialized = true
  }

  private ensureInitialized(): void {
    if (!this.initialized) {
      throw new Error(
        `Integration ${this.integrationId} has not been initialized. Call initialize() first.`,
      )
    }
  }

  async testConnection(
    config: TransitlandConfig,
  ): Promise<IntegrationTestResult> {
    if (!this.validateConfig(config)) {
      return {
        success: false,
        message: 'Invalid configuration: API key is required',
      }
    }

    try {
      // Attempt a lightweight request against Transitland tiles using the key
      const testUrl =
        'https://transit.land/api/v2/tiles/routes/tiles/0/0/0.pbf?apikey=' +
        encodeURIComponent(config.apiKey)
      const response = await budgetedFetch(IntegrationId.TRANSITLAND, testUrl)

      if (!response.ok) {
        return {
          success: false,
          message: 'Invalid API key or API error',
        }
      }

      return { success: true }
    } catch (error: any) {
      return {
        success: false,
        message: error?.message || 'Failed to connect to Transitland API',
      }
    }
  }

  validateConfig(config: TransitlandConfig): boolean {
    return Boolean(config && config.apiKey)
  }

  /**
   * Get stop details by onestop ID
   */
  async getStop(onestopId: string): Promise<any | null> {
    const startTime = Date.now()
    logger.debug(`[PERF] Transitland getStop: ${onestopId}`)
    
    this.ensureInitialized()

    try {
      const baseUrl = `${TRANSITLAND_API_BASE_URL}/stops`
      const url = `${baseUrl}/${encodeURIComponent(onestopId)}`
      
      const params = new URLSearchParams()
      params.append('apikey', this.config.apiKey)

      const fullUrl = `${url}?${params.toString()}`

      const fetchStart = Date.now()
      const response = await budgetedFetch(IntegrationId.TRANSITLAND, fullUrl)
      const fetchTime = Date.now() - fetchStart
      logger.debug(`[PERF] Transitland API fetch: ${fetchTime}ms`)

      if (!response.ok) {
        if (response.status === 404) {
          logger.debug(`[PERF] Transitland getStop (404): ${Date.now() - startTime}ms`)
          return null
        }
        logError('Transitland stop API error', undefined, {
          status: response.status,
          statusText: response.statusText,
        })
        return null
      }

      const parseStart = Date.now()
      const data = await response.json()
      const parseTime = Date.now() - parseStart
      logger.debug(`[PERF] Transitland JSON parse: ${parseTime}ms`)
      
      // Transitland API returns stops in an array
      if (data.stops && data.stops.length > 0) {
        const totalTime = Date.now() - startTime
        logger.debug(`[PERF] Transitland getStop total: ${totalTime}ms`)
        return data.stops[0]
      }
      
      logger.debug(`[PERF] Transitland getStop (no stops): ${Date.now() - startTime}ms`)
      return null
    } catch (error) {
      logError(`[PERF] Error fetching stop from Transitland (${Date.now() - startTime}ms)`, error)
      return null
    }
  }

  /**
   * Get place info by onestop ID (implements PlaceInfoCapability)
   */
  private async getPlaceInfo(
    onestopId: string,
    // Language is accepted for interface parity but unused: stop names come
    // from the agency's own GTFS feed, which publishes a single `stop_name`
    // with no translations. Renaming a stop would misidentify it on the ground.
    _options?: { language?: Language },
  ): Promise<Place | null> {
    try {
      const stop = await this.getStop(onestopId)
      if (!stop) {
        return null
      }

      // Convert Transitland stop to unified Place format
      return this.adaptStopToPlace(stop)
    } catch (error) {
      throw new IntegrationFailureError(IntegrationId.TRANSITLAND, 'getPlaceInfo', error)
    }
  }

  /**
   * Convert Transitland stop data to unified Place format
   */
  private adaptStopToPlace(stop: any): Place {
    const now = new Date().toISOString()
    
    return {
      id: `transitland:${stop.onestop_id}`,
      externalIds: {
        [SOURCE.TRANSITLAND]: stop.onestop_id,
      },
      name: {
        value: stop.stop_name || null,
        sourceId: SOURCE.TRANSITLAND,
        timestamp: now,
      },
      description: {
        value: stop.stop_desc || '',
        sourceId: SOURCE.TRANSITLAND,
        timestamp: now,
      },
      placeType: {
        value: 'Transit Stop',
        sourceId: SOURCE.TRANSITLAND,
        timestamp: now,
      },
      geometry: {
        value: {
          type: 'point',
          center: {
            lat: stop.geometry?.coordinates?.[1] || 0,
            lng: stop.geometry?.coordinates?.[0] || 0,
          },
        },
        sourceId: SOURCE.TRANSITLAND,
        timestamp: now,
      },
      photos: [],
      address: null,
      contactInfo: {
        phone: null,
        email: null,
        website: null,
        socials: {},
      },
      openingHours: null,
      amenities: {},
      transit: {
        value: {
          onestopId: stop.onestop_id,
          name: stop.stop_name,
          code: stop.stop_code,
          description: stop.stop_desc,
          timezone: stop.stop_timezone,
          wheelchairBoarding: stop.wheelchair_boarding,
        },
        sourceId: SOURCE.TRANSITLAND,
        timestamp: now,
      },
      sources: [
        {
          id: SOURCE.TRANSITLAND,
          name: 'Transitland',
          url: `https://transit.land/stops/${stop.onestop_id}`,
          updated: now,
        },
      ],
      lastUpdated: now,
      createdAt: now,
    }
  }
}
