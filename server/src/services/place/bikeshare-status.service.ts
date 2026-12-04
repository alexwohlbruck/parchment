import type { SourceReference, BikeshareStatus } from '../../types/place.types'
import {
  DEFAULT_BARRELMAN_TIMEOUT_MS,
  resolveBarrelmanConfig,
} from '../integrations/barrelman/barrelman.service'
import { logError, logger } from '../../lib/logger'

/**
 * Fetch live shared-mobility availability from Barrelman's GBFS service.
 *
 * Looks the station up by exact (systemId, stationId) when known — derived
 * from the OSM `ref:gbfs` tag — otherwise by proximity to the dock's
 * coordinates. Returns null when no matching GBFS station is found.
 */
export async function fetchBikeshareStatus(
  params: { systemId?: string; stationId?: string; lat?: number; lng?: number },
): Promise<{ status: BikeshareStatus | null; sources: SourceReference[] }> {
  const config = resolveBarrelmanConfig()
  if (!config?.host) {
    logger.debug('[Widget/Bikeshare] Barrelman not configured')
    return { status: null, sources: [] }
  }

  try {
    const queryParams = new URLSearchParams()
    if (params.systemId) queryParams.set('systemId', params.systemId)
    if (params.stationId) queryParams.set('stationId', params.stationId)
    if (params.lat != null) queryParams.set('lat', String(params.lat))
    if (params.lng != null) queryParams.set('lng', String(params.lng))

    const headers: Record<string, string> = {}
    if (config.apiKey) headers['Authorization'] = `Bearer ${config.apiKey}`

    logger.debug(`[Widget/Bikeshare] Fetching station ${params.systemId ?? ''}:${params.stationId ?? ''} from Barrelman`)
    const response = await fetch(`${config.host}/gbfs/station?${queryParams}`, {
      headers,
      signal: AbortSignal.timeout(DEFAULT_BARRELMAN_TIMEOUT_MS),
    })

    if (!response.ok) {
      // 404 just means this dock isn't in any known GBFS feed — not an error.
      if (response.status !== 404) {
        logError(`[Widget/Bikeshare] Barrelman returned ${response.status}`)
      }
      return { status: null, sources: [] }
    }

    const s = await response.json() as {
      systemId: string; stationId: string; name: string
      systemName?: string | null; operator?: string | null
      capacity: number | null
      numBikesAvailable: number; numEbikesAvailable: number
      numScootersAvailable: number; numDocksAvailable: number
      isRenting: boolean; isReturning: boolean; lastReported: string | null
    }

    const status: BikeshareStatus = {
      systemId: s.systemId,
      stationId: s.stationId,
      name: s.name,
      systemName: s.systemName ?? null,
      operator: s.operator ?? null,
      capacity: s.capacity,
      bikesAvailable: Math.max(0, s.numBikesAvailable ?? 0),
      ebikesAvailable: Math.max(0, s.numEbikesAvailable ?? 0),
      scootersAvailable: Math.max(0, s.numScootersAvailable ?? 0),
      docksAvailable: Math.max(0, s.numDocksAvailable ?? 0),
      isRenting: s.isRenting ?? true,
      isReturning: s.isReturning ?? true,
      lastReported: s.lastReported ?? null,
    }

    logger.debug(`[Widget/Bikeshare] ${status.name}: ${status.bikesAvailable + status.ebikesAvailable} bikes, ${status.docksAvailable} docks`)

    return {
      status,
      sources: [{ id: 'gbfs', name: status.systemName || status.operator || 'GBFS' }],
    }
  } catch (error) {
    logError('[Widget/Bikeshare] Barrelman station fetch failed', error)
    return { status: null, sources: [] }
  }
}
