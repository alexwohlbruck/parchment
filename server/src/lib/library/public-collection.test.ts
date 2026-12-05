import { describe, expect, test } from 'bun:test'
import type { Bookmark, Collection } from '../../types/library.types'
import { toPublicBookmark, toPublicCollection } from './public-collection'

const createdAt = new Date('2026-01-01')
const updatedAt = new Date('2026-01-02')

const collection: Collection = {
  id: 'col-1',
  userId: 'owner-1',
  isPublic: false,
  isSensitive: false,
  scheme: 'server-key',
  resharingPolicy: 'owner-only',
  publicToken: 'secret-token',
  publicRole: 'viewer',
  name: 'Coffee',
  description: 'Weekend spots',
  icon: 'Coffee',
  iconPack: 'lucide',
  iconColor: 'cobalt',
  metadataEncrypted: 'envelope',
  metadataKeyVersion: 2,
  createdAt,
  updatedAt,
}

const bookmark: Bookmark = {
  id: 'bm-1',
  externalIds: { osm: 'node/1' },
  name: 'Home',
  address: '1 Main St',
  lat: 35.2,
  lng: -80.8,
  icon: 'house',
  iconPack: 'lucide',
  iconColor: 'cobalt',
  frequentType: 'home',
  userId: 'owner-1',
  createdAt,
  updatedAt,
}

describe('toPublicCollection', () => {
  test('keeps what the public page renders and drops owner, token and encrypted metadata', () => {
    expect(toPublicCollection(collection)).toEqual({
      id: 'col-1',
      scheme: 'server-key',
      name: 'Coffee',
      description: 'Weekend spots',
      icon: 'Coffee',
      iconPack: 'lucide',
      iconColor: 'cobalt',
      publicRole: 'viewer',
      createdAt,
      updatedAt,
    })
  })
})

describe('toPublicBookmark', () => {
  test('drops the owner and the home or work label', () => {
    const shown = toPublicBookmark(bookmark)
    expect(shown).not.toHaveProperty('userId')
    expect(shown).not.toHaveProperty('frequentType')
    expect(shown).toMatchObject({ id: 'bm-1', name: 'Home', lat: 35.2, lng: -80.8 })
  })
})
