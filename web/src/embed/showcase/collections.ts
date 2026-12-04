/**
 * Collections in the library, around Greenwich Village in New York: one only
 * you can read, one a friend shared with you, one with a public link.
 */
import { defineAsyncComponent, h } from 'vue'
import { useFriendsStore } from '@/stores/friends/friends.store'
import type { Collection } from '@/types/library.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { friends } from './fixtures/friends'

const CollectionCard = defineAsyncComponent(
  () => import('@/components/library/collections/CollectionCard.vue'),
)

const STAMP = '2026-11-01T00:00:00.000Z'

function collection(fields: Partial<Collection> & Pick<Collection, 'id' | 'name' | 'scheme'>): Collection {
  return {
    userId: 'me',
    isPublic: false,
    resharingPolicy: 'owner-only',
    createdAt: STAMP,
    updatedAt: STAMP,
    iconPack: 'lucide',
    role: 'owner',
    ...fields,
  } as Collection
}

const collections: Collection[] = [
  collection({
    id: 'coffee',
    name: 'Coffee worth the walk',
    description: 'Only on this account, end-to-end encrypted',
    scheme: 'user-e2ee',
    icon: 'Coffee',
    iconColor: 'amber',
  }),
  collection({
    id: 'village',
    name: 'Saturday in the Village',
    description: 'Shared by Maya',
    scheme: 'server-key',
    icon: 'Footprints',
    iconColor: 'forest',
    role: 'editor',
    senderHandle: 'maya',
  }),
  collection({
    id: 'pizza',
    name: 'Pizza, ranked',
    description: 'Anyone with the link can see it',
    scheme: 'server-key',
    isPublic: true,
    publicToken: 'pizza',
    publicRole: 'viewer',
    icon: 'Pizza',
    iconColor: 'coral',
  }),
]

export default {
  render: () => {
    // The shared collection wears its sender's avatar, from the friends list.
    useFriendsStore().friends = friends
    return () =>
      h(
        'div',
        // A picture of the library, not a working one: signed out, every
        // action (open, the menu's edit and share) would go nowhere, and the
        // menu opens as a phone sheet inside the frame.
        { class: 'flex flex-col gap-1 pointer-events-none select-none', inert: true },
        collections.map((c) => h(CollectionCard, { key: c.id, collection: c })),
      )
  },
} satisfies ShowcaseEntry
