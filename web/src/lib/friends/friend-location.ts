import type { LocationData } from '@/lib/friends/location-data'

// A still sharer with a push route refreshes every 15 min; this allows one missed refresh.
export const LOCATION_STALE_AFTER_MS = 30 * 60_000

/** A shown fix younger than this is current enough that opening a friend asks for nothing. */
export const REQUEST_FRESH_MS = 60_000
/** How long a request waits for a fix before the page stops saying "Updating…". */
export const REQUEST_TIMEOUT_MS = 20_000
/** Live mode repeats a request this often while the friend's page is open. */
export const LIVE_INTERVAL_MS = 45_000
/** Live mode stops this long after the last interaction. */
export const LIVE_MAX_MS = 5 * 60_000

export function isLocationStale(updatedAt: Date, now: number): boolean {
  return now - updatedAt.getTime() > LOCATION_STALE_AFTER_MS
}

function isFiniteNumber(v: unknown): v is number {
  return typeof v === 'number' && Number.isFinite(v)
}

/** A decrypted payload is only drawn when its coordinates are real. */
export function isValidLocationData(v: unknown): v is LocationData {
  if (!v || typeof v !== 'object') return false
  const o = v as Record<string, unknown>
  return (
    isFiniteNumber(o.lat) &&
    isFiniteNumber(o.lng) &&
    o.lat >= -90 &&
    o.lat <= 90 &&
    o.lng >= -180 &&
    o.lng <= 180 &&
    isFiniteNumber(o.timestamp)
  )
}

/** Later rows win; a re-delivery of the same row is harmless either way. */
export function isNewerSample(existing: Date | undefined, incoming: Date): boolean {
  if (Number.isNaN(incoming.getTime())) return false
  return !existing || incoming.getTime() >= existing.getTime()
}


/**
 * Friends who share only on request never appear on the map, except the one
 * whose page is open, whose fix the viewer just asked for.
 */
export function visibleOnMap<T extends { friendHandle: string }>(
  locations: T[],
  onRequestHandles: ReadonlySet<string>,
  revealedHandle: string | null,
): T[] {
  const revealed = revealedHandle?.toLowerCase()
  return locations.filter((l) => {
    const handle = l.friendHandle.toLowerCase()
    return !onRequestHandles.has(handle) || handle === revealed
  })
}
