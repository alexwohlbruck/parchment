import type {
  Place,
  WidgetResponse,
  RelatedPlacesData,
  RelatedPlacesStrategy,
  RelatedParent,
} from '../../types/place.types'
import { WidgetType } from '../../types/place.types'
import { SOURCE } from '../../constants/sources'
import { integrationManager } from '../integrations'
import { IntegrationCapabilityId } from '../../types/integration.types'
import {
  OverpassIntegration,
} from '../integrations/overpass/overpass-integration'
import {
  BarrelmanIntegration,
} from '../integrations/barrelman/barrelman-integration'
import { matchTags } from '../../lib/osm/osm-presets'
import { buildPlaceIcon } from '../../lib/place/place-icon'
import { logError, logger } from '../../lib/logger'
import { scoreAndRankChildren } from '../../lib/place/related-children'
import { isContainingPlace } from '../../lib/place/containing-area'
import { getPlaceOsmTags } from '../../lib/place/place-tags'

function getBarrelmanInstance(): BarrelmanIntegration | null {
  const record = integrationManager
    .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.SPATIAL_CHILDREN)
    .find((r) => r.integrationId === 'barrelman')
  return record
    ? (integrationManager.getCachedIntegrationInstance(record) as BarrelmanIntegration | null)
    : null
}

function getBarrelmanContainsInstance(): BarrelmanIntegration | null {
  const record = integrationManager
    .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.SPATIAL_PARENTS)
    .find((r) => r.integrationId === 'barrelman')
  return record
    ? (integrationManager.getCachedIntegrationInstance(record) as BarrelmanIntegration | null)
    : null
}

function getOverpassInstance(): OverpassIntegration | null {
  const record = integrationManager
    .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.SEARCH_CATEGORY)
    .find((r) => r.integrationId === 'overpass')
  return record
    ? (integrationManager.getCachedIntegrationInstance(record) as OverpassIntegration | null)
    : null
}

/**
 * Fetch related places using the appropriate strategy.
 */
export async function fetchRelatedPlaces(
  params: Record<string, string>,
): Promise<WidgetResponse<RelatedPlacesData>> {
  const strategy = (params.strategy || 'children') as RelatedPlacesStrategy
  const osmId = params.osmId || ''
  const lat = parseFloat(params.lat || '0')
  const lng = parseFloat(params.lng || '0')
  const presetIds = (params.presetIds || '').split(',').filter(Boolean)
  const placeId = params.placeId || ''
  const limit = parseInt(params.limit || '20', 10)
  const offset = parseInt(params.offset || '0', 10)

  // Parse optional bounding box (passed from place.geometry.value.bounds)
  const south = params.south ? parseFloat(params.south) : undefined
  const west = params.west ? parseFloat(params.west) : undefined
  const north = params.north ? parseFloat(params.north) : undefined
  const east = params.east ? parseFloat(params.east) : undefined
  const bbox = (south !== undefined && west !== undefined && north !== undefined && east !== undefined)
    ? { south, west, north, east }
    : undefined

  let children: Place[] = []
  let parents: RelatedParent[] = []
  let hasMore = false

  switch (strategy) {
    case 'children': {
      const result = await fetchChildrenInArea(osmId, presetIds, placeId, lat, lng, bbox, limit, offset)
      children = result.children
      hasMore = result.hasMore
      break
    }
    case 'parent':
      parents = await fetchParentPlaces(osmId, lat, lng, false)
      break
    case 'admin':
      parents = await fetchParentPlaces(osmId, lat, lng, true)
      break
  }

  return {
    type: WidgetType.RELATED_PLACES,
    data: {
      value: { strategy, children, parents, centerLat: lat, centerLng: lng, hasMore, offset },
      sourceId: SOURCE.OSM,
      timestamp: new Date().toISOString(),
    },
    sources: (children.length || parents.length)
      ? [{ id: SOURCE.OSM, name: 'OpenStreetMap', url: 'https://www.openstreetmap.org' }]
      : [],
  }
}

/**
 * Children strategy: find POIs within an OSM area.
 * Uses bounding box query when bounds are available (preferred: faster, more reliable).
 * Falls back to Overpass area query when no bounds provided.
 */
async function fetchChildrenInArea(
  osmId: string,
  presetIds: string[],
  excludePlaceId: string,
  centerLat: number,
  centerLng: number,
  bbox?: { south: number; west: number; north: number; east: number },
  limit = 20,
  offset = 0,
): Promise<{ children: Place[]; hasMore: boolean }> {
  // Try Barrelman first
  const barrelman = getBarrelmanInstance()
  if (barrelman) {
    try {
      logger.debug(`[Widget/RelatedPlaces] Fetching children via Barrelman for ${osmId} (limit=${limit}, offset=${offset})`)
      const children = await barrelman.getChildren(osmId, presetIds, limit + 1, offset, centerLat, centerLng)
      if (children.length || offset > 0) {
        const hasMore = children.length > limit
        const page = children.slice(0, limit).filter((p) => p.id !== excludePlaceId)
        logger.debug(`[Widget/RelatedPlaces] Barrelman returned ${page.length} children (hasMore=${hasMore})`)
        return { children: page, hasMore }
      }
    } catch (error) {
      logger.debug({ err: error }, '[Widget/RelatedPlaces] Barrelman children query failed, falling back to Overpass')
    }
  }

  // Fallback: Overpass
  const overpass = getOverpassInstance()
  if (!overpass) {
    logger.debug('[Widget/RelatedPlaces] Overpass integration not configured')
    return { children: [], hasMore: false }
  }

  logger.debug(`[Widget/RelatedPlaces] Fetching children in ${osmId} for ${presetIds.length} categories via Overpass (bbox: ${bbox ? 'yes' : 'no'})`)
  const places = await overpass.searchByCategoryInArea(osmId, presetIds, { limit: 50, bbox })

  const ranked = scoreAndRankChildren(places, excludePlaceId, presetIds, centerLat, centerLng)
  const page = ranked.slice(offset, offset + limit)
  const hasMore = ranked.length > offset + limit
  return { children: page, hasMore }
}

/**
 * Parent strategy: find the most specific interesting area spatially containing this place.
 * Uses Overpass is_in() as the primary source — works purely on geometry, so it finds
 * spatial parents (e.g. the park containing a playground) even without explicit OSM
 * relation membership.
 */
async function fetchParentPlaces(
  osmId: string,
  lat: number,
  lng: number,
  adminOnly: boolean,
): Promise<RelatedParent[]> {
  if (!lat || !lng) return []

  // Try Barrelman first for spatial contains queries
  {
    const barrelman = getBarrelmanContainsInstance()
    if (barrelman) {
      try {
        logger.debug(`[Widget/Parent] Finding containers via Barrelman for (${lat},${lng})`)
        const containers = await barrelman.getContainingAreas(lat, lng, osmId)
        if (containers.length) {
          // Filter self-references: c.id is "osm/way/123", osmId is "way/123"
          const places = containers.filter((c) => isContainingPlace(getPlaceOsmTags(c)))
          const nonSelf = osmId
            ? places.filter((c) => {
                const cOsmId = c.externalIds?.[SOURCE.OSM] || ''
                return cOsmId !== osmId && c.id !== osmId && c.id !== `osm/${osmId}`
              })
            : places
          logger.debug(`[Widget/Parent] Barrelman returned ${nonSelf.length} containers`)
          if (nonSelf.length) {
            return nonSelf.map((c) => ({
              id: c.id,
              name: c.name?.value || 'Unknown',
              placeType: c.placeType?.value,
              icon: c.icon,
            }))
          }
        }
      } catch (error) {
        logger.debug({ err: error }, '[Widget/Parent] Barrelman contains query failed, falling back')
      }
    }
  }

  if (!adminOnly) {
    // Fallback: Overpass is_in for spatial containment
    const overpass = getOverpassInstance()
    if (overpass && lat && lng) {
      try {
        logger.debug(`[Widget/Parent] Finding containers for (${lat},${lng}) via Overpass is_in`)
        const containers = await overpass.findContainingAreas(lat, lng)
        if (containers.length) {
          // Filter out self-reference and building parts
          const nonSelf = containers.filter((c) => {
            if (c.id === osmId || c.id === `osm/${osmId}`) return false
            if (c.tags?.['building:part']) return false
            return isContainingPlace(c.tags || {})
          })
          logger.debug(`[Widget/Parent] Found ${nonSelf.length} containers via is_in (${containers.length - nonSelf.length} self-refs removed)`)
          if (nonSelf.length) {
            return nonSelf.map((c) => ({
              id: c.id,
              name: c.name,
              placeType: c.placeType,
              icon: buildPlaceIcon(matchTags(c.tags || {}, 'area')),
              tags: c.tags,
            }))
          }
        }
      } catch (error) {
        logError('[Widget/Parent] is_in query failed', error)
      }
    }
  }

  return []
}
