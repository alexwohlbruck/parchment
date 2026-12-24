import type { BuildingAtPoint } from '../../types/integration/search-capabilities.types'

const HOUSE_BUILDINGS = new Set([
  'house', 'detached', 'semidetached_house', 'bungalow', 'farm', 'cabin',
])
/** Untyped outlines, which is how most US houses are mapped. */
const GENERIC_BUILDINGS = new Set(['yes', 'residential'])
/** Larger than nearly any detached house, smaller than most apartment blocks and stores. */
const MAX_HOUSE_FOOTPRINT_M2 = 450
const BUSINESS_KEYS = ['amenity', 'shop', 'office', 'craft', 'tourism', 'leisure', 'healthcare', 'name']

/** A single-family house, where the car goes in the driveway rather than a lot. */
export function isSingleFamilyHome(building: BuildingAtPoint | null): boolean {
  if (!building?.detached) return false
  const { tags, areaM2 } = building
  if (BUSINESS_KEYS.some((key) => tags[key])) return false
  if (HOUSE_BUILDINGS.has(tags.building)) return true
  return GENERIC_BUILDINGS.has(tags.building) && areaM2 != null && areaM2 <= MAX_HOUSE_FOOTPRINT_M2
}
