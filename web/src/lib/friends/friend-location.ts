import type { LocationData } from '@/lib/friends/location-data'

// The apps refresh a still sharer every 5 min; this allows one missed refresh.
export const LOCATION_STALE_AFTER_MS = 10 * 60_000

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

