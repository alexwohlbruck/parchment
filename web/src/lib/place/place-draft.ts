import type { Place, PlaceDraft } from '@/types/place.types'

/** A place found on the web that has a location, so it can go on the map and open its page. */
export function isPlaced(place: PlaceDraft): place is Place {
  return !!place.geometry
}
