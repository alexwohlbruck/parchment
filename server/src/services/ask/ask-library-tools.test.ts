import { beforeEach, describe, expect, mock, test } from 'bun:test'
import type { AskContext } from './ask-tool-base'

mock.module('../auth/auth.service', () => ({
  hasPermission: (held: string[], rule: string) => held.includes(rule),
}))
mock.module('../auth/permissions.service', () => ({
  getPermissions: async () => ['library:write'],
}))

let existing: { bookmark: { id: string }; collectionIds: string[] } | null = null
const mockCreate = mock(async (_params: any, _collectionIds: string[]) => ({}))
const mockUpdate = mock(async (_id: string, _userId: string, _updates: any) => null)
mock.module('../library/bookmarks.service', () => ({
  getBookmarks: async () => [
    { id: 'b1', name: "Joe's", address: '7 Carmine St', lat: 40.73, lng: -73.99, collectionIds: ['pizza', 'theirs'] },
    { id: 'b2', name: 'Home', frequentType: 'home', lat: 40.7, lng: -73.95, collectionIds: [] },
  ],
  searchBookmarks: async (_userId: string, query: string) => (query === 'joe' ? [{ id: 'b1' }] : []),
  getFrequentBookmarks: async () => [],
  createBookmark: mockCreate,
  updateBookmark: mockUpdate,
  findBookmarkByExternalIds: async () => existing,
}))
mock.module('../library/collections.service', () => ({
  getCollections: async () => [
    { id: 'private', userId: 'u1', scheme: 'user-e2ee', name: null, metadataEncrypted: 'x', archivedAt: null },
    { id: 'first', userId: 'u1', scheme: 'server-key', name: null, metadataEncrypted: null, archivedAt: null },
    { id: 'legacy', userId: 'u1', scheme: 'server-key', name: null, metadataEncrypted: 'x', archivedAt: null },
    { id: 'pizza', userId: 'u1', scheme: 'server-key', name: 'Pizza', metadataEncrypted: null, archivedAt: null },
    { id: 'gone', userId: 'u1', scheme: 'server-key', name: 'Gone', metadataEncrypted: null, archivedAt: new Date() },
  ],
  getSharedCollections: async () => [
    { id: 'theirs', userId: 'u2', scheme: 'server-key', name: 'Their picks', archivedAt: null, senderHandle: 'sam@parchment.app' },
    { id: 'secret', userId: 'u2', scheme: 'user-e2ee', name: null, archivedAt: null, senderHandle: 'sam@parchment.app' },
  ],
  getBookmarksInCollection: async (id: string, ownerId: string) =>
    id === 'pizza' && ownerId === 'u1'
      ? Array.from({ length: 104 }, (_, i) => ({ name: `Pizza ${i + 1}`, lat: 40.7, lng: -74 }))
      : id === 'theirs' && ownerId === 'u2'
        ? [{ name: 'Lucali', address: '575 Henry St', lat: 40.68, lng: -74 }]
        : [],
}))
mock.module('../user/vehicle.service', () => ({ getUserVehicles: async () => [], getActiveVehicles: async () => [] }))
mock.module('../search/geocoding.service', () => ({
  forwardGeocode: async () => ({ results: [] }),
  reverseGeocode: async () => ({ results: [] }),
}))
mock.module('../place/place-enrichment.service', () => ({
  lookupEnrichedPlaceById: async () => null,
}))

const { libraryTools } = await import('./ask-library-tools')
const tool = (name: string) => libraryTools.find((t) => t.name === name)!

const joes = {
  id: 'osm/node/1',
  externalIds: { osm: 'node/1' },
  name: { value: "Joe's Pizza" },
  address: { value: { formatted: '7 Carmine St' } },
  icon: { icon: 'pizza', iconPack: 'lucide', category: 'food' },
  geometry: { value: { center: { lat: 40.7306, lng: -73.9894 } } },
} as any

function context(): AskContext {
  return {
    userId: 'u1',
    language: 'en-US',
    places: new Map(),
    units: 'metric',
    vehicles: [],
    now: new Date('2026-11-20T15:00:00Z'),
    seen: new Map([[joes.id, joes]]),
    reviews: new Map(),
    routes: new Map(),
    sources: new Map(),
    emit: () => {},
  }
}

beforeEach(() => {
  existing = null
  mockCreate.mockClear()
  mockUpdate.mockClear()
})

describe('my_collections', () => {
  test('lists every readable collection, archived and shared ones too, with a few of their places', async () => {
    expect(await tool('my_collections').run({}, context())).toEqual([
      { id: 'first', name_hidden: true, places: 0 },
      { id: 'legacy', name_hidden: true, places: 0 },
      { id: 'pizza', name: 'Pizza', places: 104, for_example: ['Pizza 1', 'Pizza 2', 'Pizza 3'] },
      { id: 'gone', name: 'Gone', places: 0, archived: true, save_place: false },
      {
        id: 'theirs',
        name: 'Their picks',
        places: 1,
        for_example: ['Lucali'],
        shared_by: 'sam@parchment.app',
        save_place: false,
      },
    ])
  })
})

type Page = { total: number; next_offset?: number; places: { name: string }[] }

describe('collection_places', () => {
  test('pages through every place in a collection', async () => {
    const first = (await tool('collection_places').run({ collection_id: 'pizza' }, context())) as Page
    expect(first).toMatchObject({ collection: 'Pizza', total: 104, next_offset: 100 })
    expect(first.places).toHaveLength(100)
    const rest = (await tool('collection_places').run({ collection_id: 'pizza', offset: 100 }, context())) as Page
    expect(rest.places.map((place) => place.name)).toEqual(['Pizza 101', 'Pizza 102', 'Pizza 103', 'Pizza 104'])
    expect(rest.next_offset).toBeUndefined()
  })

  test("reads a collection shared with the user from its owner's places", async () => {
    expect(await tool('collection_places').run({ collection_id: 'theirs' }, context())).toEqual({
      collection: 'Their picks',
      total: 1,
      places: [{ name: 'Lucali', address: '575 Henry St', lat: 40.68, lng: -74 }],
    })
  })

  test('refuses private and unknown collections', async () => {
    for (const id of ['secret', 'private', 'nope']) {
      await expect(tool('collection_places').run({ collection_id: id }, context())).rejects.toThrow(`Unknown collection ${id}`)
    }
  })
})

describe('saved_places', () => {
  test('lists every saved place with the ids of the collections it is in', async () => {
    expect(await tool('saved_places').run({}, context())).toEqual({
      total: 2,
      places: [
        { name: "Joe's", address: '7 Carmine St', lat: 40.73, lng: -73.99, collection_ids: ['pizza', 'theirs'] },
        { name: 'Home', kind: 'home', lat: 40.7, lng: -73.95 },
      ],
    })
  })

  test('filters by query', async () => {
    const result = (await tool('saved_places').run({ query: 'joe' }, context())) as Page
    expect(result.places.map((place) => place.name)).toEqual(["Joe's"])
  })
})

describe('save_place', () => {
  test('saves a found place into the chosen collection', async () => {
    const result = await tool('save_place').run({ place: joes.id, collection_id: 'pizza' }, context())
    expect(mockCreate.mock.calls[0]).toEqual([
      {
        userId: 'u1',
        externalIds: { osm: 'node/1' },
        name: "Joe's Pizza",
        address: '7 Carmine St',
        lat: 40.7306,
        lng: -73.9894,
        icon: 'pizza',
        iconPack: 'lucide',
      },
      ['pizza'],
    ])
    expect(result).toEqual({ saved: true, name: "Joe's Pizza", collection: 'Pizza' })
  })

  test('adds a place already saved elsewhere to the first collection instead of saving it twice', async () => {
    existing = { bookmark: { id: 'bm-1' }, collectionIds: ['pizza'] }
    await tool('save_place').run({ place: joes.id }, context())
    expect(mockCreate).not.toHaveBeenCalled()
    expect(mockUpdate.mock.calls[0]).toEqual(['bm-1', 'u1', { collectionIds: ['pizza', 'first'] }])
  })

  test('refuses bare coordinates and collections it may not write', async () => {
    await expect(tool('save_place').run({ place: { lat: 1, lng: 2 } }, context())).rejects.toThrow(
      'Only a place a tool returned',
    )
    await expect(tool('save_place').run({ place: joes.id, collection_id: 'private' }, context())).rejects.toThrow(
      'Unknown collection private',
    )
  })
})
