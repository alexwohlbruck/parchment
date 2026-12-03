import type { TripsResponse } from '@/types/directions.types'

// ── Plan cache (sessionStorage) ─────────────────────────────────────
// One entry: the latest plan, keyed by its full request (minus volatile
// fields). Survives refresh within the tab; cross-device sharing goes
// through the URL → re-plan → trip-signature match path instead.
const PLAN_CACHE_KEY = 'parchment:last-plan'
export const PLAN_CACHE_TTL_MS = 30 * 60_000
/** A leave-now plan goes stale as its trains leave; past this, plan afresh. */
export const LEAVE_NOW_CACHE_TTL_MS = 2 * 60_000

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function planCacheKey(request: any): string {
  const { requestId: _id, availableVehicles: _v, ...stable } = request
  const waypoints = stable.waypoints.map(({ heading: _h, speed: _s, ...wp }: { heading?: number; speed?: number }) => wp)
  return JSON.stringify({ ...stable, waypoints })
}

export function readPlanCache(key: string, ttlMs: number): TripsResponse | null {
  try {
    const raw = sessionStorage.getItem(PLAN_CACHE_KEY)
    if (!raw) return null
    const entry = JSON.parse(raw)
    if (entry.key !== key) return null
    if (Date.now() - entry.savedAt > ttlMs) return null
    return entry.response as TripsResponse
  } catch {
    return null
  }
}

export function writePlanCache(key: string, response: TripsResponse) {
  try {
    sessionStorage.setItem(
      PLAN_CACHE_KEY,
      JSON.stringify({ key, savedAt: Date.now(), response }),
    )
  } catch {
    // Quota exceeded or storage unavailable — the URL re-plan path
    // still recovers the trip, just without identical ids.
  }
}
