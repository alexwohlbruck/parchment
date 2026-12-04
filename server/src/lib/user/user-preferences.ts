import type { UserPreferences } from '../../schema/user-preferences.schema'
import type { AskPreferences } from '../../types/ask-preferences.types'
import { resolveAskPreferences } from '../ask/preferences'
import { APP_PREFERENCE_SECTIONS, type AppPreferences } from '../../types/app-preferences.types'
import { TRIP_MODE_TOKENS } from '../../types/departure-profile.types'
import {
  SORT_PREFERENCES,
  type NavigationPreferences,
  type RoutingPreferenceSlices,
} from '../../types/navigation-preferences.types'

export interface UserPreferencesResponse {
  language: string
  unitSystem: string
  navigation: NavigationPreferences
  ask: AskPreferences
  app: AppPreferences
}

type Blob = Record<string, unknown>

const isBlob = (value: unknown): value is Blob =>
  typeof value === 'object' && value !== null && !Array.isArray(value)

function normalizeRouting(value: unknown): RoutingPreferenceSlices | undefined {
  if (!isBlob(value) || !isBlob(value.general) || !isBlob(value.mode)) return undefined
  const mode = Object.fromEntries(
    Object.entries(value.mode).filter((entry): entry is [string, Blob] => isBlob(entry[1])),
  )
  return { general: value.general, mode }
}

/** Drops anything stored that is no longer valid, leaving never-saved sections absent. */
export function normalizeNavigationPreferences(stored: unknown): NavigationPreferences {
  const raw = isBlob(stored) ? stored : {}
  const excluded = raw.excludedModes
  const routing = normalizeRouting(raw.routing)
  return {
    ...(Array.isArray(excluded) && {
      excludedModes: TRIP_MODE_TOKENS.filter(token => excluded.includes(token)),
    }),
    ...('sortPreference' in raw && {
      sortPreference: SORT_PREFERENCES.find(sort => sort === raw.sortPreference) ?? null,
    }),
    ...(routing && { routing }),
    ...(isBlob(raw.speech) && { speech: raw.speech }),
    ...(isBlob(raw.guidance) && { guidance: raw.guidance }),
  }
}

/** Keeps the sections that were saved as objects, leaving the rest absent. */
export function normalizeAppPreferences(stored: unknown): AppPreferences {
  const raw = isBlob(stored) ? stored : {}
  return Object.fromEntries(
    APP_PREFERENCE_SECTIONS.flatMap((section) => {
      const value = raw[section]
      return isBlob(value) ? [[section, value]] : []
    }),
  )
}

export function toPreferencesResponse(
  prefs: Pick<UserPreferences, 'language' | 'unitSystem' | 'navigation' | 'ask' | 'app'>,
): UserPreferencesResponse {
  return {
    language: prefs.language,
    unitSystem: prefs.unitSystem,
    navigation: normalizeNavigationPreferences(prefs.navigation),
    ask: resolveAskPreferences(prefs.ask),
    app: normalizeAppPreferences(prefs.app),
  }
}
