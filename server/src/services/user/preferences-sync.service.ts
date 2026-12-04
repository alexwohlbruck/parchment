import { toPreferencesResponse } from '../../lib/user/user-preferences'
import { publish } from '../realtime/event-bus.service'
import {
  getOrCreateUserPreferences,
  updateUserPreferences,
} from './user-preferences.service'

type PreferencesPatch = Parameters<typeof updateUserPreferences>[1]

/**
 * Saves the sections sent and pushes the result to the user's other clients.
 * `origin` is the sending client's id, echoed so it can skip its own change.
 */
export async function savePreferences(
  userId: string,
  patch: PreferencesPatch,
  origin?: string,
) {
  const updates: PreferencesPatch = {}
  if (patch.language !== undefined) updates.language = patch.language
  if (patch.unitSystem !== undefined) updates.unitSystem = patch.unitSystem
  if (patch.navigation !== undefined) updates.navigation = patch.navigation
  if (patch.ask !== undefined) updates.ask = patch.ask
  if (patch.app !== undefined) updates.app = patch.app
  if (!Object.keys(updates).length) {
    return toPreferencesResponse(await getOrCreateUserPreferences(userId))
  }
  const response = toPreferencesResponse(await updateUserPreferences(userId, updates))
  publish(
    'preferences:updated',
    { ...response, origin },
    { localUserIds: [userId], remoteHandles: [] },
  )
  return response
}
