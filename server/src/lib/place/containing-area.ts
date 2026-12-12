/** Boundaries that partition the map for some system rather than naming a place you are "in". */
const NON_PLACE_BOUNDARIES = new Set(['timezone', 'postal_code', 'political', 'census', 'statistical', 'maritime'])

export function isContainingPlace(tags: Record<string, string>): boolean {
  return !NON_PLACE_BOUNDARIES.has(tags.boundary)
}
