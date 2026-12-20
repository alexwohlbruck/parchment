type TaggedArea = { tags?: Record<string, string> | null }

const DRIVEWAY_BUILDINGS = new Set([
  'house', 'detached', 'semidetached_house', 'bungalow', 'farm', 'cabin',
])

/** Admin boundaries and named districts say where a point is, not what it is. */
function isDistrict(tags: Record<string, string>): boolean {
  return !!(tags.boundary || tags.place)
}

/**
 * Whether the innermost area around a destination is a house or a residential
 * subdivision, where the car goes in the driveway rather than a lot.
 * `areas` are smallest first, as the containing-areas lookup returns them.
 */
export function isHomeDestination(areas: TaggedArea[]): boolean {
  const innermost = areas.find((area) => area.tags && !isDistrict(area.tags))?.tags
  if (!innermost) return false
  return innermost.landuse === 'residential' || DRIVEWAY_BUILDINGS.has(innermost.building)
}
