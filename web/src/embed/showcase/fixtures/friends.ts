/**
 * Two friends in Seattle on the same server: Maya, whom you share with for the
 * afternoon and who is down at Pike Place Market, and Theo, not shared with yet.
 */
import type { Friendship } from '@/services/friends/friends.service'
import type { FriendLocation } from '@/composables/friends/useFriendLocations'

function friendship(handle: string, name: string): Friendship {
  return {
    id: handle,
    userId: 'me',
    friendHandle: handle,
    friendSigningKey: null,
    friendEncryptionKey: null,
    friendName: name,
    friendPicture: null,
    status: 'accepted',
    establishedAt: '2026-09-02T18:00:00.000Z',
    createdAt: '2026-09-02T18:00:00.000Z',
  }
}

export const friends: Friendship[] = [
  friendship('maya', 'Maya Okafor'),
  friendship('theo', 'Theo Lindqvist'),
]

/** Maya's position from a minute ago, at Pike Place Market. */
export function mayaLocation(): FriendLocation {
  const updatedAt = new Date(Date.now() - 60_000)
  const lngLat = { lng: -122.3421, lat: 47.6094 }
  return {
    friendHandle: 'maya',
    friendAlias: 'maya',
    friendName: 'Maya Okafor',
    location: { ...lngLat, accuracy: 8, timestamp: updatedAt.getTime() },
    updatedAt,
    lngLat,
  }
}
