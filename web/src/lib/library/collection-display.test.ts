import { describe, test, expect } from 'vitest'
import { collectionIcon, savedPlaceBadges } from './collection-display'
import type { Collection } from '@/types/library.types'

const base = {
  id: 'c',
  userId: 'u',
  isPublic: false,
  scheme: 'user-e2ee',
  resharingPolicy: 'owner-only',
  createdAt: '',
  updatedAt: '',
} satisfies Collection

describe('collectionIcon', () => {
  test('a locked collection shows a lock, never a stale icon', () => {
    expect(
      collectionIcon({ ...base, locked: true, icon: 'Coffee', iconColor: 'rose' }),
    ).toEqual({ icon: 'Lock', iconPack: 'lucide', color: 'parchment' })
  })

  test('an open collection shows its own icon', () => {
    expect(
      collectionIcon({ ...base, icon: 'cafe', iconPack: 'maki', iconColor: 'rose' }),
    ).toEqual({ icon: 'cafe', iconPack: 'maki', color: 'rose' })
  })
})

describe('savedPlaceBadges', () => {
  const coffee = { ...base, id: 'coffee', icon: 'Coffee', iconColor: 'amber' }
  const byId = new Map([[coffee.id, coffee]])

  test('wears each collection the place is in', () => {
    expect(savedPlaceBadges({ collectionIds: ['coffee', 'gone'] }, byId)).toEqual([
      { icon: 'Coffee', iconPack: 'lucide', color: 'amber' },
    ])
  })

  test('a place saved nowhere in particular wears a bookmark', () => {
    expect(savedPlaceBadges({}, byId)).toEqual([
      { icon: 'Bookmark', iconPack: 'lucide', color: 'cobalt' },
    ])
  })

  test('leaves out the collection being viewed', () => {
    expect(savedPlaceBadges({ collectionIds: ['coffee'] }, byId, 'coffee')).toEqual([])
  })

  test('a frequent place already says so through its own icon', () => {
    expect(savedPlaceBadges({ frequentType: 'home' }, byId)).toEqual([])
  })
})
