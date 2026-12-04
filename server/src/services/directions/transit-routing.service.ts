import {
  IntegrationCapabilityId,
  type IntermodalRouteRequest,
  type TransitRouteResponse,
  type StopRouteResult,
  type StationEntrance,
  type EntranceQuery,
  type StopDeparturesQuery,
} from '../../types/integration.types'
import type { EntrancePurpose } from '../../lib/transit/entrance-choice'
import type { StopBoard } from '../../lib/transit/route-options'
import { integrationManager } from '../integrations'
import type { TransitPriority } from '../../lib/transit/request-gate'

/**
 * Transit routing service — bridges the integration system to the
 * TransitRoutingCapability.
 *
 * Follows the same delegation pattern as RoutingService: look up the
 * highest-priority integration that provides TRANSIT_ROUTING, then
 * forward calls to its capability implementation.
 */
export class TransitRoutingService {
  /**
   * Intermodal routing with pre/post-transit mode selection.
   *
   * Requires MOTIS to have OSM street data loaded. Falls back to the
   * capability's plain transit route if it doesn't support intermodal.
   */
  async getIntermodalRoute(
    request: IntermodalRouteRequest,
    priority?: TransitPriority,
  ): Promise<TransitRouteResponse> {
    const capability = this.getTransitRoutingCapability()
    if (capability.getIntermodalRoute) {
      return capability.getIntermodalRoute(request, priority)
    }
    return capability.getTransitRoute(request)
  }

  /**
   * Get routes serving a specific stop.
   */
  async getRoutesForStop(
    feedId: string,
    stopId: string,
  ): Promise<StopRouteResult[]> {
    const capability = this.getTransitRoutingCapability()
    return capability.getRoutesForStop(feedId, stopId)
  }

  /**
   * Find the nearest station entrance to a coordinate.
   * Used to replace station centroids with actual entrance locations
   * for walking directions during transfers.
   * Returns null if no entrance found or capability not available.
   */
  async getNearestEntrance(
    lat: number,
    lon: number,
    maxDistanceM?: number,
    wheelchair?: boolean,
    purpose?: EntrancePurpose,
  ): Promise<StationEntrance | null> {
    try {
      const capability = this.getTransitRoutingCapability()
      if (capability.getNearestEntrance) {
        // await so a rejected promise is caught here, not surfaced to callers
        return await capability.getNearestEntrance(lat, lon, maxDistanceM, wheelchair, purpose)
      }
      return null
    } catch {
      return null
    }
  }

  /** Every entrance near a coordinate, or null when the provider can't list them. */
  async findEntrances(lat: number, lon: number, query: EntranceQuery): Promise<StationEntrance[] | null> {
    try {
      return (await this.getTransitRoutingCapability().findEntrances?.(lat, lon, query)) ?? null
    } catch {
      return null
    }
  }

  /** Departure boards for a stop, or null when they cannot be had. */
  async getStopDepartures(query: StopDeparturesQuery): Promise<StopBoard[] | null> {
    try {
      const capability = this.getTransitRoutingCapability()
      return (await capability.getStopDepartures?.(query)) ?? null
    } catch {
      return null
    }
  }

  /**
   * Resolve the TransitRoutingCapability from the highest-priority
   * configured integration, or throw if none is available.
   */
  private getTransitRoutingCapability() {
    const integrations =
      integrationManager.getConfiguredIntegrationsByCapability(
        IntegrationCapabilityId.TRANSIT_ROUTING,
      )

    if (integrations.length === 0) {
      throw new Error('No transit routing integrations configured')
    }

    const instance = integrationManager.getCachedIntegrationInstance(
      integrations[0],
    )

    if (!instance || !instance.capabilities.transitRouting) {
      throw new Error(
        `Transit routing integration ${integrations[0].integrationId} not available or not initialized`,
      )
    }

    return instance.capabilities.transitRouting
  }
}

export const transitRoutingService = new TransitRoutingService()
