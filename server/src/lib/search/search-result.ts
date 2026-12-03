import { SearchResult, AutocompleteResult } from '../../types/search.types'
import { Bookmark } from '../../types/library.types'
import { Place } from '../../types/place.types'
import { type BrandSummary } from '../../types/integration.types'
import { resolvePresetIcon } from '../category/place-categories'
import { hasArrivalPoints } from '../place/arrival-points'

/**
 * Convert a CategoryResult/preset to a SearchResult
 */
export function convertPresetToSearchResult(preset: any): SearchResult {
  // Resolve preset icon (usually maki-prefixed) to icon name + pack, falling
  // back through the preset's own family rather than to a pin.
  const resolvedIcon = resolvePresetIcon(preset.id, preset.icon)

  return {
    id: preset.id,
    type: 'category',
    title: preset.name,
    // Only use the description if it's human-readable — raw OSM tag fallbacks
    // like "amenity=library" (key=value, no spaces) are not useful to show.
    description: preset.description && !/^\S+=\S+$/.test(preset.description)
      ? preset.description
      : undefined,
    icon: resolvedIcon.icon,
    iconPack: resolvedIcon.iconPack,
    iconCategory: preset.iconCategory,
    metadata: {
      category: {
        tags: preset.tags,
        addTags: preset.addTags,
        geometry: preset.geometry,
      },
    },
  }
}

/**
 * Convert a brand catalog row to a SearchResult ("See all McDonald's
 * locations"). The client renders the "See all locations" label + count; we
 * carry the brand key + representative location for navigation.
 */
export function convertBrandToSearchResult(brand: BrandSummary): SearchResult {
  return {
    id: brand.brandKey,
    type: 'brand',
    title: brand.name,
    icon: 'Store',
    iconPack: 'lucide',
    metadata: {
      brand: {
        brandKey: brand.brandKey,
        name: brand.name,
        wikidata: brand.wikidata ?? undefined,
        locationCount: brand.locationCount,
        category: brand.category ?? undefined,
        logoUrl: brand.logoUrl ?? undefined,
        lat: brand.repLat ?? undefined,
        lng: brand.repLng ?? undefined,
      },
    },
  }
}

/** Ways and relations have an outline to look inside; nodes are only a point. */
function hasOutline(id: string): boolean {
  return id.startsWith('osm/way/') || id.startsWith('osm/relation/')
}

/**
 * Convert a full SearchResult to a lightweight AutocompleteResult
 */
export function convertToAutocompleteResult(result: SearchResult): AutocompleteResult {
  // Extract coordinates from metadata based on result type
  let lat: number | undefined, lng: number | undefined
  let category: AutocompleteResult['category'] | undefined
  let brand: AutocompleteResult['brand'] | undefined
  let arrivalPresetId: string | undefined

  if (result.type === 'bookmark' && result.metadata.bookmark) {
    lat = result.metadata.bookmark.lat
    lng = result.metadata.bookmark.lng
  } else if (result.type === 'place' && result.metadata.place) {
    lat = result.metadata.place.geometry.value.center.lat
    lng = result.metadata.place.geometry.value.center.lng
    const presetId = result.metadata.place.icon?.presetId
    if (hasOutline(result.id) && hasArrivalPoints(presetId)) arrivalPresetId = presetId
  } else if (result.type === 'category' && result.metadata.category) {
    // Categories don't have coordinates, but include category metadata
    category = result.metadata.category
  } else if (result.type === 'brand' && result.metadata.brand) {
    brand = result.metadata.brand
    lat = result.metadata.brand.lat
    lng = result.metadata.brand.lng
  } else if (
    (result.type === 'transit_route' || result.type === 'transit_stop') &&
    result.metadata.place
  ) {
    lat = result.metadata.place.geometry.value.center.lat
    lng = result.metadata.place.geometry.value.center.lng
  }

  return {
    id: result.id,
    type: result.type,
    title: result.title,
    description: result.description,
    icon: result.icon,
    iconPack: result.iconPack,
    iconCategory: result.iconCategory,
    color: result.color,
    lat,
    lng,
    category,
    brand,
    transitLine: result.metadata.transitLine,
    transitStop: result.metadata.transitStop,
    ...(arrivalPresetId && { arrivalPresetId }),
  }
}

/**
 * Convert a bookmark to a search result
 */
export function convertBookmarkToSearchResult(bookmark: Bookmark): SearchResult {
  const presetIcons: Record<string, string> = {
    home: 'Home',
    work: 'Building',
    school: 'GraduationCap',
  }

  // Type guard for preset type
  const validFrequentType =
    bookmark.frequentType &&
    ['home', 'work', 'school'].includes(bookmark.frequentType)
      ? (bookmark.frequentType as 'home' | 'work' | 'school')
      : undefined

  // Determine description based on preset type
  let description: string | undefined
  if (validFrequentType) {
    // For preset bookmarks, use the preset type as description (capitalized)
    description =
      validFrequentType.charAt(0).toUpperCase() + validFrequentType.slice(1)
  } else {
    // For non-preset bookmarks, use "Bookmarked • street address" format
    // TODO: i18n
    if (bookmark.address) {
      description = `Bookmarked • ${bookmark.address}`
    } else {
      description = 'Bookmarked'
    }
  }

  return {
    id: bookmark.id,
    type: 'bookmark',
    title: bookmark.name,
    description: description,
    icon: validFrequentType
      ? presetIcons[validFrequentType] || bookmark.icon
      : bookmark.icon,
    color: bookmark.iconColor,
    metadata: {
      bookmark: {
        id: bookmark.id,
        // Pass the raw type through so `custom` frequents aren't dropped;
        // only canonical types (home/work/school) get a fixed icon above.
        frequentType: (bookmark.frequentType || undefined) as
          | 'home'
          | 'work'
          | 'school'
          | 'custom'
          | undefined,
        iconColor: bookmark.iconColor,
        address: bookmark.address || undefined,
        lat: bookmark.lat,
        lng: bookmark.lng,
        externalIds: bookmark.externalIds as Record<string, string>,
      },
    },
  }
}

/**
 * Convert a Place object to a SearchResult
 */
export function convertPlaceToSearchResult(place: Place): SearchResult {
  // A GTFS line or GTFS-only stop riding the place pipeline: type it so the
  // client opens the transit views instead of the place detail view.
  if (place.transitLine || place.transitStop) {
    const line = place.transitLine
    const name = place.name?.value
    const title = line?.shortName && name && line.shortName !== name
      ? `${line.shortName} · ${name}`
      : name || line?.shortName || 'Transit'
    return {
      id: place.id,
      type: line ? 'transit_route' : 'transit_stop',
      title,
      description: place.summary || place.placeType?.value,
      icon: place.icon?.icon || 'TrainFront',
      iconPack: place.icon?.iconPack,
      metadata: {
        place,
        transitLine: line ?? undefined,
        transitStop: place.transitStop ?? undefined,
      },
    }
  }

  const placeType = place.placeType?.value || ''

  // For places, use street address as description if we have both name and address
  // This helps distinguish between place names and address lookups
  let address = ''

  if (place.address?.value) {
    // Use formatted address if available
    if (place.address.value.formatted) {
      address = place.address.value.formatted
    } else {
      // Build formatted address from components (for Pelias results)
      const addr = place.address.value
      const parts = []

      if (addr.street1) parts.push(addr.street1)
      if (addr.locality) parts.push(addr.locality)
      if (addr.region && addr.postalCode) {
        parts.push(`${addr.region} ${addr.postalCode}`)
      } else if (addr.region) {
        parts.push(addr.region)
      } else if (addr.postalCode) {
        parts.push(addr.postalCode)
      }
      if (addr.country) parts.push(addr.country)

      address = parts.join(', ')
    }
  }

  const description = placeType && address
    ? `${placeType} · ${address}`
    : placeType || address

  return {
    id: place.id,
    type: 'place',
    title: place.name?.value || 'Unknown Place',
    description,
    icon: place.icon?.icon || 'MapPin',
    iconPack: place.icon?.iconPack,
    iconCategory: place.icon?.category,
    metadata: {
      place: place,
    },
  }
}
