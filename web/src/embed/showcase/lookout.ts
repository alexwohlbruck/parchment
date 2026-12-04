/**
 * Lookout, in Seattle: friends sharing where they are, and your own vehicles
 * where you left them. The tabs are the page's own; Trackers is the app's
 * list over a car parked near Pike Place and a bike at home. Invitations
 * needs an identity this signed-out page doesn't have, so it is shown, not
 * opened.
 */
import { defineAsyncComponent, h, ref } from 'vue'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { shareExpiry, type LocationShareState, type ShareDuration } from '@/lib/friends/share-duration'
import { useVehiclesStore } from '@/stores/vehicles.store'
import type { UserVehicle } from '@/types/trip.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { friends, mayaLocation } from './fixtures/friends'

const FriendCard = defineAsyncComponent(() => import('@/components/friends/FriendCard.vue'))
const VehicleList = defineAsyncComponent(() => import('@/components/vehicles/VehicleList.vue'))

const STAMP = '2026-09-02T18:00:00.000Z'

function vehicles(): UserVehicle[] {
  const ago = (min: number) => new Date(Date.now() - min * 60_000).toISOString()
  return [
    {
      id: 'car',
      type: 'car',
      energyType: 'hybrid',
      name: 'The car',
      isActive: true,
      lastKnownLocation: { lat: 47.6097, lng: -122.3422 },
      locationSource: 'manual',
      locationUpdatedAt: ago(25),
      createdAt: STAMP,
      updatedAt: STAMP,
    },
    {
      id: 'bike',
      type: 'bike',
      name: 'Commuter',
      isActive: true,
      lastKnownLocation: { lat: 47.6205, lng: -122.3212 },
      locationSource: 'manual',
      locationUpdatedAt: ago(60 * 5),
      createdAt: STAMP,
      updatedAt: STAMP,
    } as UserVehicle,
  ]
}

export default {
  render: () => {
    useVehiclesStore().vehicles = vehicles()
    const tab = ref('friends')
    const shares = ref<Record<string, LocationShareState>>({
      maya: { enabled: true, expiresAt: shareExpiry('4h') },
    })
    const share = (handle: string, duration: ShareDuration) =>
      (shares.value = { ...shares.value, [handle]: { enabled: true, expiresAt: shareExpiry(duration) } })
    const stop = (handle: string) =>
      (shares.value = { ...shares.value, [handle]: { enabled: false, expiresAt: null } })
    const location = mayaLocation()

    return () =>
      h('div', { class: 'p-3' }, [
        h(
          Tabs,
          { modelValue: tab.value, 'onUpdate:modelValue': (v: string | number) => (tab.value = String(v)), class: 'flex flex-col' },
          () => [
            h('div', { class: '-mx-3 px-3 flex items-end border-b', style: 'width: calc(100% + 1.5rem)' }, [
              h(TabsList, { variant: 'linear', class: 'border-b-0' }, () => [
                h(TabsTrigger, { value: 'friends', variant: 'linear' }, () => 'Friends'),
                h(TabsTrigger, { value: 'trackers', variant: 'linear' }, () => 'Trackers'),
                h(TabsTrigger, { value: 'invitations', variant: 'linear', count: 1, disabled: true }, () => 'Invitations'),
              ]),
            ]),
            h(TabsContent, { value: 'friends', class: 'pt-2' }, () =>
              h(
                'div',
                { class: 'flex flex-col gap-2' },
                friends.map((friend) =>
                  h(FriendCard, {
                    key: friend.id,
                    friend,
                    friendLocation: friend.friendHandle === 'maya' ? location : undefined,
                    locationConfig: shares.value[friend.friendHandle],
                    onShare: share,
                    onStopSharing: stop,
                  }),
                ),
              ),
            ),
            h(TabsContent, { value: 'trackers', class: 'pt-2' }, () => h(VehicleList)),
          ],
        ),
      ])
  },
} satisfies ShowcaseEntry
