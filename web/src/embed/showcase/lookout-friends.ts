/**
 * The list under the Lookout picture on the landing page, in downtown Seattle:
 * a friend sharing where they are, and a bike tracker where it was left.
 * Lookout follows people and things alike, so one of each. A picture of the
 * list, not a working one: signed out, sharing and the menus would go nowhere.
 */
import { defineAsyncComponent, h } from 'vue'
import { shareExpiry } from '@/lib/friends/share-duration'
import { useVehiclesStore } from '@/stores/vehicles.store'
import type { FriendLocation } from '@/composables/friends/useFriendLocations'
import type { Friendship } from '@/services/friends/friends.service'
import type { UserVehicle } from '@/types/trip.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { friends as fixtureFriends } from './fixtures/friends'

const FriendCard = defineAsyncComponent(() => import('@/components/friends/FriendCard.vue'))
const VehicleList = defineAsyncComponent(() => import('@/components/vehicles/VehicleList.vue'))

const STAMP = '2026-09-02T18:00:00.000Z'

const friend: Friendship = { ...fixtureFriends[0]!, id: 'abed', friendHandle: 'abed', friendName: 'Abed Nadir' }

/** Abed's position from a minute ago, at Pike Place Market. */
function abedLocation(): FriendLocation {
  const updatedAt = new Date(Date.now() - 60_000)
  const lngLat = { lng: -122.3421, lat: 47.6094 }
  return {
    friendHandle: 'abed',
    friendAlias: 'abed',
    friendName: 'Abed Nadir',
    location: { ...lngLat, accuracy: 8, timestamp: updatedAt.getTime() },
    updatedAt,
    lngLat,
  }
}

/** A bike locked up by the Seattle Art Museum a quarter of an hour ago. */
function bike(): UserVehicle {
  return {
    id: 'bike',
    type: 'bike',
    name: "Alex's bike",
    isActive: true,
    lastKnownLocation: { lat: 47.6073, lng: -122.338 },
    locationSource: 'manual',
    locationUpdatedAt: new Date(Date.now() - 15 * 60_000).toISOString(),
    createdAt: STAMP,
    updatedAt: STAMP,
  } as UserVehicle
}

export default {
  render: () => {
    useVehiclesStore().vehicles = [bike()]
    const location = abedLocation()
    const share = { enabled: true, expiresAt: shareExpiry('1h') }
    return () =>
      h('div', { class: 'flex flex-col gap-1 pointer-events-none select-none', inert: true }, [
        h(FriendCard, { friend, friendLocation: location, locationConfig: share }),
        h(VehicleList),
      ])
  },
} satisfies ShowcaseEntry
