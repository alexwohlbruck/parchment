/** Boundaries that partition the map for some system rather than naming a place you are "in". */
const NON_PLACE_BOUNDARIES = new Set(['timezone', 'postal_code', 'political', 'census', 'statistical', 'maritime'])

const NEIGHBOURHOOD_PLACES = new Set(['neighbourhood', 'suburb', 'quarter'])

export function isContainingPlace(tags: Record<string, string>): boolean {
  return !NON_PLACE_BOUNDARIES.has(tags.boundary)
}

function isMappedNeighbourhood(tags: Record<string, string>): boolean {
  return NEIGHBOURHOOD_PLACES.has(tags.place) || (tags.boundary === 'place' && !tags.place)
}

/** A sub-municipal admin boundary that says nothing about what it is, like a New York community board. */
function isBareDistrict(tags: Record<string, string>): boolean {
  return tags.boundary === 'administrative' && !tags.place && !tags.border_type && Number(tags.admin_level) >= 9
}

/**
 * The areas worth saying a point is in. A bare district is dropped where a
 * mapped neighbourhood covers the same point, since it only partitions those.
 */
export function containingPlaces<T>(areas: T[], tagsOf: (area: T) => Record<string, string>): T[] {
  const places = areas.filter(area => isContainingPlace(tagsOf(area)))
  if (!places.some(area => isMappedNeighbourhood(tagsOf(area)))) return places
  return places.filter(area => !isBareDistrict(tagsOf(area)))
}
