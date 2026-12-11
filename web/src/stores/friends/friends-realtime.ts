/**
 * Realtime handlers for the friends store.
 *
 * V1 approach: refetch the relevant list on each friendship / invitation
 * event. The store doesn't currently expose upsert/delete-by-id methods
 * (see `friends.store.ts`), so going through `loadFriends` /
 * `loadInvitations` is the idempotent path.
 *
 * Refetch cost is bounded — the friends list is small — and the
 * simplicity is worth it. A follow-up can add delta methods if we see
 * this hurting responsiveness on large accounts.
 */

import { useFriendsStore } from '@/stores/friends/friends.store'
import { useAuthStore } from '@/stores/auth.store'
import { registerRealtimeHandlers } from '@/services/realtime/realtime-events'
import { PermissionId } from '@/types/auth.types'
import { useLocationSettingsStore } from '@/stores/friends/location-settings.store'
import { useLocationService } from '@/services/friends/location-share.service'
import { useFriendLocations } from '@/composables/friends/useFriendLocations'
import { appEventBus } from '@/lib/event-bus'

function logRefetchFailure(err: unknown) {
  console.warn('[friends] realtime refetch failed', err)
}

/** Guard — skip the fetch when the user lacks SOCIAL_READ (free tier). */
function canReadSocial(): boolean {
  return useAuthStore().permissions.includes(PermissionId.SOCIAL_READ)
}

function refetchFriends() {
  if (!canReadSocial()) return
  useFriendsStore().loadFriends().catch(logRefetchFailure)
}

function refetchInvitations() {
  if (!canReadSocial()) return
  useFriendsStore().loadInvitations().catch(logRefetchFailure)
}

function refetchAll() {
  if (!canReadSocial()) return
  useFriendsStore().loadAll().catch(logRefetchFailure)
}

/**
 * Either a friend changed whether they share only on request, or this user
 * changed their own setting on another device.
 */
function applySharingSettings(payload: unknown) {
  const o = (payload ?? {}) as { senderHandle?: unknown; locationOnRequest?: unknown; notifyOnLook?: unknown }
  if (typeof o.notifyOnLook === 'boolean') {
    useLocationSettingsStore().notifyOnLook = o.notifyOnLook
    return
  }
  if (typeof o.senderHandle !== 'string' || typeof o.locationOnRequest !== 'boolean') return
  const friendsStore = useFriendsStore()
  const handle = o.senderHandle.toLowerCase()
  friendsStore.friends = friendsStore.friends.map((f) =>
    f.friendHandle.toLowerCase() === handle ? { ...f, locationOnRequest: o.locationOnRequest as boolean } : f,
  )
  if (o.locationOnRequest) useFriendLocations().removeLocation(o.senderHandle)
}

/** A share was turned on or off from another of the user's devices. */
async function refreshShares() {
  if (!canReadSocial()) return
  try {
    const configs = await useLocationService().getE2eeConfigs()
    for (const friend of useFriendsStore().friends) {
      const config = configs.find((c) => c.friendHandle === friend.friendHandle)
      appEventBus.emit('location-config:changed', {
        friendHandle: friend.friendHandle,
        enabled: config?.enabled ?? false,
        expiresAt: config?.expiresAt ?? null,
      })
    }
  } catch (err) {
    logRefetchFailure(err)
  }
}

registerRealtimeHandlers('friends', {
  'location-settings:changed': applySharingSettings,
  'location-share:changed': () => void refreshShares(),
  'friendship:created': refetchAll,
  'friendship:removed': refetchFriends,
  'friend-invitation:created': refetchInvitations,
  'friend-invitation:rejected': refetchInvitations,
  'friend-invitation:cancelled': refetchInvitations,
  // Profile changes (alias / display name) affect friendship rows' cached
  // friend_name / friend_picture — refetch to keep labels current.
  'user:profile-updated': refetchFriends,
  // On reconnect, catch up on anything missed while offline.
  'realtime:reconnected': refetchAll,
})
