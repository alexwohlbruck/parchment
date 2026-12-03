import type { OpeningHours } from '../../types/place.types'
import { parseOpeningHours, type OpeningHoursContext } from './opening-hours'
import { isPermanentlyClosedByOsmTags } from '../osm/lifecycle'

/**
 * Parse OSM opening hours text
 * @param tags OSM tags object
 * @param context Place location, used for solar times and holiday calendars
 * @returns OpeningHours object
 */
export function parseOsmHours(
  tags: Record<string, string>,
  context: OpeningHoursContext = {},
): OpeningHours {
  const openingHours: OpeningHours = {
    regularHours: [],
    isOpen24_7: false,
    isPermanentlyClosed: false,
    isTemporarilyClosed: false,
  }

  // Permanently closed wins over every other status: a retired place routinely
  // keeps the opening_hours it had when it was alive, including "24/7".
  if (isPermanentlyClosedByOsmTags(tags) || tags.opening_hours === 'closed') {
    openingHours.isPermanentlyClosed = true
    return openingHours
  }

  if (
    tags.opening_hours === 'temporary closed' ||
    tags.temporary === 'closed'
  ) {
    openingHours.isTemporarilyClosed = true
    return openingHours
  }

  return parseOpeningHours(tags.opening_hours, context) ?? openingHours
}
