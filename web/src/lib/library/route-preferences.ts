import type { RouteMode, RoutePreferences } from '@/types/routes.types'
import type { RoutingPreferences } from '@/types/trip.types'

/** The engine's routing preferences for what a route was planned for; driving takes none. */
export function routingPreferencesFor(
  mode: RouteMode,
  preferences: RoutePreferences | undefined,
): Partial<RoutingPreferences> {
  if (!preferences || mode === 'driving') return {}
  const out: Partial<RoutingPreferences> = {}
  if (preferences.avoidHills) out.hills = 0
  if (mode === 'cycling') {
    if (preferences.preferPaved) out.surfaceQuality = 1
    if (preferences.bicycleType) out.bicycleType = preferences.bicycleType
  }
  return out
}

/** The preferences that change the route in `mode`, so switching modes doesn't carry stale ones into a save. */
export function preferencesFor(
  mode: RouteMode,
  preferences: RoutePreferences,
): RoutePreferences | undefined {
  if (mode === 'driving') return undefined
  const { avoidHills, preferPaved, bicycleType } = preferences
  const kept: RoutePreferences =
    mode === 'cycling' ? { avoidHills, preferPaved, bicycleType } : { avoidHills }
  const set = Object.fromEntries(Object.entries(kept).filter(([, value]) => value)) as RoutePreferences
  return Object.keys(set).length ? set : undefined
}
