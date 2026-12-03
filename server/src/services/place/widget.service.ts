import type { Place, TransitDeparture, TransitStopInfo, TransitTransferStation, WidgetDescriptor, WidgetResponse, SourceReference, RelatedPlacesData, RelatedPlacesStrategy, RelatedParent, BikeshareStatus } from '../../types/place.types'
import { WidgetType, WidgetDataType } from '../../types/place.types'
import { SOURCE } from '../../constants/sources'
import { integrationManager } from '../integrations'
import { IntegrationCapabilityId } from '../../types/integration.types'
import { OverpassIntegration } from '../integrations/overpass/overpass-integration'
import { BarrelmanIntegration } from '../integrations/barrelman/barrelman-integration'
import { resolveBarrelmanConfig } from '../integrations/barrelman/barrelman.service'
import { isTransitStop, getGTFSRouteTypesFromTags, isRailStopWithinStation } from '../../lib/transit/stop-tags'
import { getPlaceOsmTags } from '../../lib/place/place-tags'
import { resolveBoardWindow, shapeBoard } from '../../lib/transit/departure-board'
import { matchTags } from '../../lib/osm/osm-presets'
import { buildPlaceIcon } from '../../lib/category/place-categories'
import * as turf from '@turf/turf'
import { resolveDisplayChips } from '../../lib/place/display-chips'
import { logError, logger } from '../../lib/logger'
import { DEFAULT_LANGUAGE, type Language } from '../../lib/i18n/languages'
import { translate } from '../../lib/i18n/translate'
import { fetchBikeshareStatus } from './bikeshare-status.service'
import { fetchRelatedPlaces } from './related-places.service'
import { fetchTransitDepartures } from '../transit/departures.service'

/**
 * Fetch widget data by type. Dispatches to the appropriate handler.
 */
export async function fetchWidgetData(
  type: WidgetType,
  params: Record<string, string>,
): Promise<WidgetResponse> {
  switch (type) {
    case WidgetType.TRANSIT: {
      const lat = params.lat ? parseFloat(params.lat) : NaN
      const lng = params.lng ? parseFloat(params.lng) : NaN
      const limit = params.limit ? parseInt(params.limit, 10) : undefined
      // How far ahead the board reaches, in minutes. The client sends the wider
      // window when the rider asks for more than the opening view.
      const windowMinutes = params.window ? parseInt(params.window, 10) : undefined

      if (isNaN(lat) || isNaN(lng)) {
        throw new Error('Missing lat/lng parameters for transit widget')
      }

      const { departures, transferStations, stopInfo, routes, hasMore, sources } =
        await fetchTransitDepartures(
        {
          lat,
          lng,
          feedId: params.feedId || undefined,
          stopId: params.stopId || undefined,
          routeTypes: params.routeTypes || undefined,
          name: params.name || undefined,
          complex: params.complex === '1' || params.complex === 'true',
        },
        { limit, windowMinutes },
      )

      const transitInfo: TransitStopInfo = {
        departures,
        transferStations,
        routes,
        hasMore,
        windowMinutes: resolveBoardWindow(windowMinutes).windowMinutes,
        name: stopInfo?.name,
        code: stopInfo?.code,
        feedId: stopInfo?.feedId,
        stopId: stopInfo?.stopId,
        parentStation: stopInfo?.parentStation,
        timezone: stopInfo?.timezone,
        lat,
        lng,
        // Preserve onestop ID if passed through (for tile layer linking)
        ...(params.onestopIds ? {
          onestopId: params.onestopIds.split(',')[0],
          onestopIds: params.onestopIds.split(','),
        } : {}),
      }

      return {
        type: WidgetType.TRANSIT,
        data: {
          value: transitInfo,
          sourceId: 'barrelman',
          timestamp: new Date().toISOString(),
        },
        sources,
      }
    }

    case WidgetType.BIKESHARE: {
      const { status, sources } = await fetchBikeshareStatus({
        systemId: params.systemId || undefined,
        stationId: params.stationId || undefined,
        lat: params.lat ? parseFloat(params.lat) : undefined,
        lng: params.lng ? parseFloat(params.lng) : undefined,
      })

      return {
        type: WidgetType.BIKESHARE,
        data: {
          value: status,
          sourceId: 'gbfs',
          timestamp: new Date().toISOString(),
        },
        sources,
      }
    }

    case WidgetType.RELATED_PLACES: {
      return await fetchRelatedPlaces(params)
    }

    case WidgetType.OSM_TAGS: {
      const tags = params.tagsJson ? JSON.parse(params.tagsJson) as Record<string, string> : {}
      return {
        type: WidgetType.OSM_TAGS,
        data: {
          value: tags,
          sourceId: SOURCE.OSM,
          timestamp: new Date().toISOString(),
        },
        sources: Object.keys(tags).length > 0
          ? [{ id: SOURCE.OSM, name: 'OpenStreetMap', url: 'https://www.openstreetmap.org' }]
          : [],
      }
    }

    default:
      throw new Error(`Unknown widget type: ${type}`)
  }
}

// ─── Related Places ─────────────────────────────────────────────────────────
