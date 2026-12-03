import type {
  Place,
  WidgetDescriptor,
  WidgetResponse,
  RelatedPlacesStrategy,
} from '../../types/place.types'
import { WidgetType, WidgetDataType } from '../../types/place.types'
import { SOURCE } from '../../constants/sources'
import {
  isTransitStop,
  getGTFSRouteTypesFromTags,
  isRailStopWithinStation,
} from '../transit/stop-tags'
import { getPlaceOsmTags } from './place-tags'
import { resolveDisplayChips } from './display-chips'
import { DEFAULT_LANGUAGE, type Language } from '../i18n/languages'
import { translate } from '../i18n/translate'

/**
 * Check if a place is a transit stop based on its OSM tags/type.
 * Used to detect transit stops that don't have stored transit info.
 */
function isPlaceTransitStopFromTags(place: Place): boolean {
  const placeType = typeof place.placeType === 'string'
    ? place.placeType
    : place.placeType?.value || ''
  return isTransitStop(placeType, getPlaceOsmTags(place))
}

// ─── Integration helpers ─────────────────────────────────────────────────────

/** Tags already shown in other UI sections — don't repeat them */
const EXCLUDE_OSM_TAG_KEYS = new Set([
  // Names — shown in title
  'name', 'old_name', 'alt_name', 'short_name', 'official_name', 'loc_name', 'int_name',
  // Metadata / editorial
  'source', 'created_by', 'note', 'fixme', 'FIXME', 'todo', 'description',
  // Contact — shown in contact section
  'phone', 'fax', 'email', 'website', 'url',
  // Hours — shown in hours section
  'opening_hours', 'service_times',
  // External references
  'wikidata', 'wikipedia', 'wikimedia_commons', 'is_in', 'geonames', 'image', 'mapillary',
  // GBFS station link — consumed by the bikeshare widget, not human-readable
  'ref:gbfs',
  // Primary type classification keys — these ARE the place type shown as the subtitle
  // e.g. amenity=bicycle_parking is already "Bicycle Parking", shop=bakery is already "Bakery"
  'amenity', 'shop', 'tourism', 'leisure', 'office', 'craft', 'healthcare',
  'natural', 'historic', 'highway', 'railway', 'waterway', 'building',
  'man_made', 'public_transport', 'landuse', 'boundary', 'type',
  'emergency', 'power', 'military', 'sport', 'aeroway', 'place', 'barrier',
])

const EXCLUDE_OSM_TAG_PREFIXES = [
  'addr:', 'source:', 'contact:', 'name:', 'old_name:', 'opening_hours:',
  'alt_name:', 'official_name:', 'check_date', 'survey:date', 'disused:',
  // website:* sub-keys (website:menu, website:facebook, etc.) are surfaced in the contact panel
  'website:',
  // Bulk-import bookkeeping IDs (USGS, NYC DoITT, Census TIGER, …)
  'gnis:', 'nycdoitt:', 'tiger:', 'nhd:', 'NHD:', 'lacounty:', 'chicago:',
  'massgis:', 'osak:', 'nhs:',
]

/** Wikidata QID pattern — these are reference IDs, not useful to display */
const WIKIDATA_QID_RE = /^Q\d+$/

/** Return a copy of tags with noise/redundant keys removed */
function filterOsmTags(tags: Record<string, string>): Record<string, string> {
  const result: Record<string, string> = {}
  for (const [key, value] of Object.entries(tags)) {
    if (EXCLUDE_OSM_TAG_KEYS.has(key)) continue
    if (EXCLUDE_OSM_TAG_PREFIXES.some(p => key.startsWith(p))) continue
    if (!value || value.trim() === '') continue
    // Skip Wikidata QID values — they're external reference IDs, not readable info
    if (WIKIDATA_QID_RE.test(value.trim())) continue
    result[key] = value
  }
  return result
}

/**
 * Inspect a place and return the list of widget descriptors that apply.
 * These descriptors tell the client which widgets to render and what
 * params to pass when fetching widget data.
 */
export function resolveWidgetDescriptors(
  place: Place,
  language: Language = DEFAULT_LANGUAGE,
): WidgetDescriptor[] {
  const descriptors: WidgetDescriptor[] = []

  // ── 1. Transit (ASYNC) ──────────────────────────────────────────────────────
  // Detect transit stops by either stored transit info or OSM tags.
  // Departure data is fetched from Barrelman (MOTIS) using coordinates.
  const transitInfo = place.transit?.value
  const hasTransitInfo = transitInfo && (transitInfo.onestopId || transitInfo.stopId || transitInfo.feedId)
  const isTransitByTags = place.geometry?.value?.center && isPlaceTransitStopFromTags(place)

  if (hasTransitInfo || isTransitByTags) {
    const center = place.geometry?.value?.center
    if (center) {
      // The mode the place's own tags claim, so the stop search prefers a stop
      // of that mode over whatever happens to be closest.
      const tags = getPlaceOsmTags(place)
      const routeTypes = getGTFSRouteTypesFromTags(tags)
      const stationName = transitInfo?.name || place.name?.value

      descriptors.push({
        type: WidgetType.TRANSIT,
        dataType: WidgetDataType.ASYNC,
        title: transitInfo?.name || place.name?.value || 'Transit Departures',
        estimatedHeight: 200,
        params: {
          lat: String(center.lat),
          lng: String(center.lng),
          ...(transitInfo?.feedId ? { feedId: transitInfo.feedId } : {}),
          ...(transitInfo?.stopId ? { stopId: transitInfo.stopId } : {}),
          ...(routeTypes.length ? { routeTypes: routeTypes.join(',') } : {}),
          // The station's own name settles which GTFS stop these coordinates
          // belong to. Nearest-wins gets it wrong wherever a neighbouring
          // station's platforms sit closer to the node than the station's own.
          ...(stationName ? { name: stationName } : {}),
          ...(isRailStopWithinStation(tags) ? { complex: '1' } : {}),
          // Keep onestopIds for backwards compatibility with cached data
          ...(transitInfo?.onestopId ? { onestopIds: (transitInfo.onestopIds || [transitInfo.onestopId]).join(',') } : {}),
        },
      })
    }
  }

  // ── 1.5 Bikeshare / shared-mobility dock (ASYNC) ─────────────────────────────
  // Resolve live GBFS availability for rental docks. The exact station is found
  // from the OSM `ref:gbfs` tag (`systemId:stationId`); a proximity match on the
  // dock's coordinates covers docks that lack the tag.
  {
    const tags = place.tags || {}
    const refGbfs = tags['ref:gbfs']
    let systemId: string | undefined
    let stationId: string | undefined
    if (refGbfs) {
      const sep = refGbfs.indexOf(':')
      if (sep > 0) {
        systemId = refGbfs.slice(0, sep).trim()
        stationId = refGbfs.slice(sep + 1).trim()
      }
    }

    const amenity = tags.amenity
    const isRentalDock =
      amenity === 'bicycle_rental' ||
      amenity === 'scooter_rental' ||
      amenity === 'kick_scooter_rental'
    // Dockless/free-floating rental areas have no capacity to report.
    const isDockingStation = tags.bicycle_rental !== 'dockless'

    const center = place.geometry?.value?.center
    const hasExactRef = Boolean(systemId && stationId)

    if (hasExactRef || (isRentalDock && isDockingStation && center)) {
      descriptors.push({
        type: WidgetType.BIKESHARE,
        dataType: WidgetDataType.ASYNC,
        title: 'Availability',
        estimatedHeight: 104,
        params: {
          ...(systemId ? { systemId } : {}),
          ...(stationId ? { stationId } : {}),
          ...(center ? { lat: String(center.lat), lng: String(center.lng) } : {}),
        },
      })
    }
  }

  // ── 2. OSM Tags (STATIC) + Display Chips ──────────────────────────────────
  // Extract chip-eligible tags first, then embed remaining tags in the widget.
  {
    const rawTags = place.tags
    if (rawTags && Object.keys(rawTags).length > 0) {
      // Resolve display chips from raw tags
      const { chips, remainingTags } = resolveDisplayChips(rawTags, translate(language))
      if (chips.length > 0) {
        place.displayChips = chips
      }

      // Use remaining tags (chip keys removed) for the list-item widget
      const filtered = filterOsmTags(remainingTags)
      if (Object.keys(filtered).length > 0) {
        // Pre-build the full WidgetResponse so the client can render immediately.
        const staticResponse: WidgetResponse = {
          type: WidgetType.OSM_TAGS,
          data: {
            value: filtered,
            sourceId: SOURCE.OSM,
            timestamp: new Date().toISOString(),
          },
          sources: [{ id: SOURCE.OSM, name: 'OpenStreetMap', url: 'https://www.openstreetmap.org' }],
        }
        descriptors.push({
          type: WidgetType.OSM_TAGS,
          dataType: WidgetDataType.STATIC,
          title: 'Details',
          estimatedHeight: 0, // not used — static widgets render without a skeleton
          params: {
            staticData: JSON.stringify(staticResponse),
          },
        })
      }
    }
  }

  // ── 3. Related Places (ASYNC) ────────────────────────────────────────────
  {
    const osmId = place.externalIds?.[SOURCE.OSM]
    const osmType = osmId?.split('/')[0]
    const center = place.geometry?.value?.center
    const bounds = place.geometry?.value?.bounds
    const placeTypeLower = place.placeType?.value?.toLowerCase() || ''

    const hasBounds = Boolean(place.geometry?.value?.bounds)
    const isAreaPlace = osmType === 'way' || osmType === 'relation' || hasBounds
    const adminTypes = ['city', 'town', 'village', 'suburb', 'neighbourhood', 'borough', 'county', 'state', 'country']
    const isAdminPlace = adminTypes.includes(placeTypeLower)

    // A "container" is an area place with defined nearby categories (i.e. we know what to look for inside it)
    const hasNearbyCategories = Boolean(place.nearbyCategories?.length)
    const isContainerPlace = isAreaPlace && hasNearbyCategories

    if (center) {
      if (osmId) {
        // Children strategy: show interesting POIs inside this area
        if (isContainerPlace) {
          descriptors.push({
            type: WidgetType.RELATED_PLACES,
            dataType: WidgetDataType.ASYNC,
            title: 'Related Places',
            estimatedHeight: 110,
            params: {
              strategy: 'children' as RelatedPlacesStrategy,
              osmId,
              lat: String(center.lat),
              lng: String(center.lng),
              south: String(bounds?.minLat || ''),
              west: String(bounds?.minLng || ''),
              north: String(bounds?.maxLat || ''),
              east: String(bounds?.maxLng || ''),
              presetIds: place.nearbyCategories!.map((c) => c.presetId).join(','),
              placeId: place.id,
              limit: '20',
              offset: '0',
            },
          })
        }

        if (isAdminPlace) {
          // Admin strategy: show next-level-up administrative boundary
          descriptors.push({
            type: WidgetType.RELATED_PLACES,
            dataType: WidgetDataType.ASYNC,
            title: 'Related Places',
            estimatedHeight: 76,
            params: {
              strategy: 'admin' as RelatedPlacesStrategy,
              osmId,
              lat: String(center.lat),
              lng: String(center.lng),
              south: '', west: '', north: '', east: '',
              presetIds: '',
              placeId: place.id,
            },
          })
        } else {
          // Parent strategy: show the containing area for any non-admin place
          descriptors.push({
            type: WidgetType.RELATED_PLACES,
            dataType: WidgetDataType.ASYNC,
            title: 'Related Places',
            estimatedHeight: 76,
            params: {
              strategy: 'parent' as RelatedPlacesStrategy,
              osmId,
              lat: String(center.lat),
              lng: String(center.lng),
              south: '', west: '', north: '', east: '',
              presetIds: '',
              placeId: place.id,
            },
          })
        }
      } else {
        // No OSM ID (e.g. coordinate lookup) — still show parent containers
        descriptors.push({
          type: WidgetType.RELATED_PLACES,
          dataType: WidgetDataType.ASYNC,
          title: 'Related Places',
          estimatedHeight: 76,
          params: {
            strategy: 'parent' as RelatedPlacesStrategy,
            osmId: '',
            lat: String(center.lat),
            lng: String(center.lng),
            south: '', west: '', north: '', east: '',
            presetIds: '',
            placeId: place.id,
          },
        })
      }
    }
  }

  return descriptors
}
