import type { LngLat } from '@/types/map.types'
import type { Place } from '@/types/place.types'

export interface TappedPoi {
  poiType: string
  osmId: string | number
  name?: string | null
}

/** What a tap on a basemap POI already tells us about the place, to show while its details load. */
export function poiPartialPlace(poi: TappedPoi, lngLat: LngLat, timestamp: string): Partial<Place> {
  const sourced = <T>(value: T) => ({ value, sourceId: 'osm', timestamp })
  return {
    id: `osm/${poi.poiType}/${poi.osmId}`,
    externalIds: { osm: `${poi.poiType}/${poi.osmId}` },
    name: poi.name ? sourced(poi.name) : undefined,
    geometry: sourced({ type: 'point' as const, center: lngLat }),
    placeType: sourced('poi' as const),
  }
}
