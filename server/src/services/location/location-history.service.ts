import { logger } from '../../lib/logger'
import { IntegrationId } from '../../types/integration.enums'
import type { IntegrationCredentials } from '../../types/integration.types'
import type { LocationHistoryCapability } from '../../types/integration/location-history-capability.types'
import type {
  LocationHistoryRequest,
  PlaceVisitHistoryRequest,
} from '../../types/location-history.types'
import {
  reportIntegrationFailure,
  reportIntegrationSuccess,
} from '../integrations/core/integration-health.service'
import { mergeSavedStays, nameAirportStays } from '../../lib/location/stop-name'
import { labelFlights } from './flights.service'
import { nameStops, type FrequentLabels } from './stop-names.service'
import { labelTransitTrips } from './transit-trips.service'

/** No provider is registered to answer location history. */
export class LocationHistoryUnavailable extends Error {}

/** The provider call failed. Carries no upstream detail, which may hold URL or token fragments. */
export class LocationHistoryFailed extends Error {}

/**
 * Calls the location history provider with credentials the client sent for this
 * request only, and records the outcome against the user's integration health.
 * Dawarich is the only provider today.
 */
async function callProvider<T>(
  userId: string,
  failureLog: string,
  call: (provider: LocationHistoryCapability) => Promise<T>,
): Promise<T> {
  try {
    const { integrationManager } = await import('../integrations')
    const provider = integrationManager
      .getIntegrationRegistry()
      .getIntegration(IntegrationId.DAWARICH)?.capabilities.locationHistory

    if (!provider) {
      reportIntegrationFailure(userId, IntegrationId.DAWARICH)
      throw new LocationHistoryUnavailable()
    }

    const result = await call(provider)
    reportIntegrationSuccess(userId, IntegrationId.DAWARICH)
    return result
  } catch (err: any) {
    if (err instanceof LocationHistoryUnavailable) throw err
    logger.error(
      { err: { message: err?.message, code: err?.code, status: err?.response?.status } },
      failureLog,
    )
    reportIntegrationFailure(userId, IntegrationId.DAWARICH)
    throw new LocationHistoryFailed()
  }
}

export function fetchLocationHistory(
  userId: string,
  credentials: IntegrationCredentials,
  request: LocationHistoryRequest,
  frequentLabels: FrequentLabels = {},
) {
  return callProvider(userId, 'location-history fetch failed', async (provider) => {
    const history = await provider.getLocationHistory(credentials, request)
    const loadTrace = provider.getTrace && ((range: { start: Date; end: Date }) => provider.getTrace!(credentials, range))
    await Promise.all([
      nameStops(userId, history, frequentLabels),
      labelFlights(history, loadTrace).then(() => loadTrace && labelTransitTrips(userId, history, loadTrace)),
    ])
    nameAirportStays(history.entries)
    history.entries = mergeSavedStays(history.entries)
    return history
  })
}

export function fetchPlaceVisitHistory(
  userId: string,
  credentials: IntegrationCredentials,
  request: PlaceVisitHistoryRequest,
) {
  return callProvider(userId, 'place-visit-history fetch failed', (provider) =>
    provider.getPlaceVisitHistory(credentials, request),
  )
}
