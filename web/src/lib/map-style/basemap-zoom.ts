/**
 * How deep the tile server renders the basemap. Past a source's maxzoom the map
 * stretches its deepest tiles, so asking too deep draws nothing and too shallow is slow.
 */

export const DEFAULT_BASEMAP_MAXZOOM = 14
/** planetiler renders no deeper; a larger answer is a mistake, not a depth. */
const DEEPEST = 15

let maxzoom = DEFAULT_BASEMAP_MAXZOOM

export function isBasemapMaxzoom(value: unknown): value is number {
  return Number.isInteger(value) && (value as number) >= 0 && (value as number) <= DEEPEST
}

/** The basemap source's maxzoom for the style being built. */
export function basemapMaxzoom(): number {
  return maxzoom
}

/** Start the session on a depth a previous one read, or on the default. */
export function startBasemapMaxzoomFrom(value: unknown): void {
  maxzoom = isBasemapMaxzoom(value) ? value : DEFAULT_BASEMAP_MAXZOOM
}

/**
 * Take the tile server's answer. True when the style must be rebuilt now: only when it
 * asks for zooms the server lacks. A deeper answer waits for the next session.
 */
export function applyBasemapMaxzoom(answer: number): boolean {
  if (answer >= maxzoom) return false
  maxzoom = answer
  return true
}
