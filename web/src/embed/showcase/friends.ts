/** Live location with friends in Seattle: who can see you, and for how long. */
import { defineAsyncComponent, h, ref } from 'vue'
import { shareExpiry, type LocationShareState, type ShareDuration } from '@/lib/friends/share-duration'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { friends, mayaLocation } from './fixtures/friends'

const FriendCard = defineAsyncComponent(() => import('@/components/friends/FriendCard.vue'))

export default {
  render: () => {
    const shares = ref<Record<string, LocationShareState>>({
      maya: { enabled: true, expiresAt: shareExpiry('4h') },
    })
    const share = (handle: string, duration: ShareDuration) =>
      (shares.value = { ...shares.value, [handle]: { enabled: true, expiresAt: shareExpiry(duration) } })
    const stop = (handle: string) =>
      (shares.value = { ...shares.value, [handle]: { enabled: false, expiresAt: null } })
    const location = mayaLocation()

    return () =>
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
      )
  },
} satisfies ShowcaseEntry
