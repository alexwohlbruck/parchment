import type { Waypoint } from '@/types/map.types'
import type { Place } from '@/types/place.types'
import { getSearchResultName } from '@/lib/search/search-result'
import { CURRENT_LOCATION_ID } from '@/lib/directions/current-location'

/** The text a waypoint's field shows: its place's name, or its coordinates. */
export function waypointLabel(waypoint: Waypoint) {
  // Current location renders as a chip beside the caret, so the field itself
  // stays empty.
  if (waypoint.place?.id === CURRENT_LOCATION_ID) return ''
  if (waypoint.place) {
    const placeName = getSearchResultName(waypoint.place as Place)
    // If place exists but has no name, fall back to coordinates
    if (placeName) {
      return placeName
    }
  }
  if (waypoint.lngLat) {
    // Show coordinates as fallback if no place name available
    return `${waypoint.lngLat.lat.toFixed(5)}, ${waypoint.lngLat.lng.toFixed(
      5,
    )}`
  }
  return ''
}

/** Whether a label is the coordinate fallback rather than a name. */
export function isCoordinateLabel(text: string): boolean {
  return /^-?\d+\.\d+,\s*-?\d+\.\d+$/.test(text)
}
