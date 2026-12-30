import { describe, test, expect, beforeEach, mock } from 'bun:test'
import type { searchBookmarks } from '../library/bookmarks.service'
import type { lookupPlacesByNameAndLocation } from '../place/place-lookup.service'
import type { Bookmark } from '../../types/library.types'

// ── Mock dependencies before imports ─────────────────────────────────────────
//   (bun:test hoists mock.module() calls above import statements)

const mockSearchBookmarks = mock<typeof searchBookmarks>(async () => [])
const mockLookupPlaces = mock<typeof lookupPlacesByNameAndLocation>(async () => [])
const mockSearchCategories = mock(() => [] as any[])
const mockSearchCategoriesWithScores = mock(() => [] as any[])
const mockGetCategoryById = mock((_id: string) => null as any)

mock.module('../library/bookmarks.service', () => ({
  searchBookmarks: mockSearchBookmarks,
}))

mock.module('../place/place-lookup.service', () => ({
  lookupPlacesByNameAndLocation: mockLookupPlaces,
}))

mock.module('./category.service', () => ({
  categoryService: {
    searchCategories: mockSearchCategories,
    searchCategoriesWithScores: mockSearchCategoriesWithScores,
    getCategoryById: mockGetCategoryById,
  },
}))

const mockSearchCategoryCapability = mock(() => Promise.resolve([] as any[]))
const mockGetCachedIntegration = mock((_record: any) => null as any)
const mockGetConfiguredIntegrations = mock((_capabilityId: any) => [] as any[])

mock.module('../integrations', () => ({
  integrationManager: {
    getConfiguredIntegrationsByCapability: mockGetConfiguredIntegrations,
    getCachedIntegrationInstance: mockGetCachedIntegration,
  },
}))

const mockGetBrandSuggestions = mock(() => Promise.resolve([] as any[]))
const actualBrandService = await import('./brand.service')
mock.module('./brand.service', () => ({
  ...actualBrandService,
  getBrandSuggestions: mockGetBrandSuggestions,
}))

// ── Import under test (after mocks) ──────────────────────────────────────────
import { presetBrowseFilters, search, searchAlongRoute, searchByCategory } from './search.service'
import { PLACE_GROUPS } from '../../lib/category/place-groups'

// ── Test fixtures ─────────────────────────────────────────────────────────────

/** Helper: set up both category mocks so search() uses the scored version */
function mockCategories(presets: any[]) {
  mockSearchCategories.mockReturnValue(presets)
  mockSearchCategoriesWithScores.mockReturnValue(
    presets.map((p, i) => ({ category: p, score: 1000 - i * 100 })),
  )
}

function makePreset(overrides: Record<string, any> = {}): any {
  return {
    id: 'amenity/cafe',
    type: 'category',
    name: 'Café',
    description: undefined,
    icon: 'maki-cafe',
    iconName: 'cafe',
    iconPack: 'maki',
    tags: { amenity: 'cafe' },
    geometry: ['point', 'area'],
    aliases: [],
    ...overrides,
  }
}

function makePlace(overrides: Record<string, any> = {}): any {
  return {
    id: 'osm/node/1',
    name: { value: 'Test Café', sourceId: 'osm', timestamp: '' },
    placeType: { value: 'Café', sourceId: 'osm', timestamp: '' },
    address: {
      value: {
        street1: '123 Main St',
        locality: 'Springfield',
        region: 'IL',
        postalCode: '62701',
      },
      sourceId: 'osm',
      timestamp: '',
    },
    geometry: {
      value: { type: 'point', center: { lat: 37.77, lng: -122.41 } },
      sourceId: 'osm',
      timestamp: '',
    },
    icon: { icon: 'coffee', iconPack: 'lucide', category: 'default' },
    tags: {},
    ...overrides,
  }
}

function makeBookmark(overrides: Partial<Bookmark> = {}): Bookmark {
  return {
    id: 'bm-1',
    externalIds: {},
    name: 'Bookmark',
    address: null,
    icon: 'star',
    iconPack: 'lucide',
    iconColor: '#000',
    frequentType: null,
    userId: 'user-1',
    createdAt: new Date(0),
    updatedAt: new Date(0),
    lat: 0,
    lng: 0,
    ...overrides,
  }
}

describe('search service', () => {
  beforeEach(() => {
    mockSearchBookmarks.mockClear()
    mockLookupPlaces.mockClear()
    mockSearchCategories.mockClear()
    mockSearchCategoriesWithScores.mockClear()
    mockGetCategoryById.mockReset()
    mockGetCategoryById.mockReturnValue(null)
    mockGetCachedIntegration.mockClear()
    mockGetConfiguredIntegrations.mockClear()
    // Safe defaults
    mockSearchCategories.mockReturnValue([])
    mockSearchCategoriesWithScores.mockReturnValue([])
    mockSearchBookmarks.mockResolvedValue([])
    mockLookupPlaces.mockResolvedValue([])
    mockGetConfiguredIntegrations.mockReturnValue([])
    mockGetCachedIntegration.mockReturnValue(null)
    mockGetBrandSuggestions.mockResolvedValue([])
  })

  // ── convertPresetToSearchResult ───────────────────────────────────────────

  describe('convertPresetToSearchResult — raw tag filtering', () => {
    test('passes through human-readable descriptions unchanged', async () => {
      mockCategories([makePreset({ description: 'A place for coffee and pastries' })])
      const resp = await search('user-1', { query: 'cafe' }) as any
      expect(resp.results[0].description).toBe('A place for coffee and pastries')
    })

    test('strips raw "key=value" OSM tag descriptions (amenity=cafe)', async () => {
      mockCategories([makePreset({ description: 'amenity=cafe' })])
      const resp = await search('user-1', { query: 'cafe' }) as any
      expect(resp.results[0].description).toBeUndefined()
    })

    test('strips raw tag descriptions with underscore values (amenity=library_dropoff)', async () => {
      mockCategories([makePreset({ description: 'amenity=library_dropoff' })])
      const resp = await search('user-1', { query: 'library' }) as any
      expect(resp.results[0].description).toBeUndefined()
    })

    test('strips raw natural=bay style descriptions', async () => {
      mockCategories([makePreset({ description: 'natural=bay' })])
      const resp = await search('user-1', { query: 'bay' }) as any
      expect(resp.results[0].description).toBeUndefined()
    })

    test('allows descriptions with spaces (not raw tags)', async () => {
      mockCategories([makePreset({ description: 'Public library with books' })])
      const resp = await search('user-1', { query: 'library' }) as any
      expect(resp.results[0].description).toBe('Public library with books')
    })

    test('undefined description stays undefined', async () => {
      mockCategories([makePreset({ description: undefined })])
      const resp = await search('user-1', { query: 'cafe' }) as any
      expect(resp.results[0].description).toBeUndefined()
    })

    test('sets result type to "category" and uses preset name as title', async () => {
      mockCategories([makePreset({ name: 'Library', id: 'amenity/library' })])
      const resp = await search('user-1', { query: 'library' }) as any
      expect(resp.results[0].type).toBe('category')
      expect(resp.results[0].title).toBe('Library')
      expect(resp.results[0].id).toBe('amenity/library')
    })
  })

  // ── convertPlaceToSearchResult ─────────────────────────────────────────────

  describe('convertPlaceToSearchResult — description formatting', () => {
    const searchWithPlace = async (place: any) => {
      mockLookupPlaces.mockResolvedValueOnce([place])
      const resp = await search('user-1', { query: 'test', lat: 37.77, lng: -122.41 }) as any
      return resp.results.find((r: any) => r.type === 'place')
    }

    test('formats description as "PlaceType · built address"', async () => {
      const result = await searchWithPlace(makePlace())
      expect(result?.description).toBe('Café · 123 Main St, Springfield, IL 62701')
    })

    test('uses only placeType when address is absent', async () => {
      const result = await searchWithPlace(makePlace({ address: null }))
      expect(result?.description).toBe('Café')
    })

    test('uses only address when placeType is absent', async () => {
      const result = await searchWithPlace(makePlace({ placeType: null }))
      expect(result?.description).toBe('123 Main St, Springfield, IL 62701')
    })

    test('prefers formatted address over individually built parts', async () => {
      const place = makePlace({
        address: {
          value: {
            formatted: '123 Main St, Springfield, IL 62701, USA',
            street1: 'SHOULD NOT APPEAR',
          },
          sourceId: 'osm',
          timestamp: '',
        },
      })
      const result = await searchWithPlace(place)
      expect(result?.description).toContain('USA')
      expect(result?.description).not.toContain('SHOULD NOT APPEAR')
    })

    test('combines region and postalCode into one segment', async () => {
      const result = await searchWithPlace(makePlace())
      // "IL 62701" should appear as a single segment (not "IL, 62701")
      expect(result?.description).toContain('IL 62701')
      expect(result?.description).not.toMatch(/IL,\s*62701/)
    })

    test('emits empty description when both placeType and address are absent', async () => {
      const result = await searchWithPlace(makePlace({ placeType: null, address: null }))
      expect(result?.description).toBe('')
    })

    test('sets result type to "place" and uses place name as title', async () => {
      const result = await searchWithPlace(makePlace())
      expect(result?.type).toBe('place')
      expect(result?.title).toBe('Test Café')
    })

    test('falls back to "Unknown Place" when name is null', async () => {
      const result = await searchWithPlace(makePlace({ name: null }))
      expect(result?.title).toBe('Unknown Place')
    })
  })

  // ── search orchestration ───────────────────────────────────────────────────

  describe('search — result ordering and source selection', () => {
    test('high-relevance category results appear before place results', async () => {
      mockCategories([makePreset()])
      mockLookupPlaces.mockResolvedValue([makePlace()])
      const resp = await search('user-1', { query: 'cafe', lat: 37.77, lng: -122.41 }) as any
      const types = resp.results.map((r: any) => r.type)
      expect(types.indexOf('category')).toBeLessThan(types.indexOf('place'))
    })

    test('permanently closed places sort below every live place', async () => {
      // Barrelman ranks the closed cafe first; it still has to land last, or a
      // business that shut down takes the top slot (PAR-287).
      mockLookupPlaces.mockResolvedValue([
        makePlace({ id: 'osm/node/closed', tags: { 'disused:amenity': 'cafe' } }),
        makePlace({ id: 'osm/node/live-1', tags: { amenity: 'cafe' } }),
        makePlace({ id: 'osm/node/live-2', tags: { amenity: 'cafe' } }),
      ] as never)

      const resp = (await search('user-1', {
        query: 'cafe',
        lat: 37.77,
        lng: -122.41,
      })) as any

      expect(resp.results.map((r: any) => r.id)).toEqual([
        'osm/node/live-1',
        'osm/node/live-2',
        'osm/node/closed',
      ])
    })

    test('permanently closed places stay in the results', async () => {
      // Demoted, not dropped — someone searching a place that shut down still
      // wants to learn that it shut down.
      mockLookupPlaces.mockResolvedValue([
        makePlace({ id: 'osm/node/closed', tags: { 'disused:amenity': 'cafe' } }),
      ] as never)

      const resp = (await search('user-1', {
        query: 'cafe',
        lat: 37.77,
        lng: -122.41,
      })) as any

      expect(resp.results.map((r: any) => r.id)).toEqual(['osm/node/closed'])
    })

    test('skips category search when query is empty', async () => {
      await search('user-1', { query: '' })
      expect(mockSearchCategoriesWithScores).not.toHaveBeenCalled()
    })

    test('skips external place search when lat/lng are not provided', async () => {
      await search('user-1', { query: 'cafe' })
      expect(mockLookupPlaces).not.toHaveBeenCalled()
    })

    test('calls external place search with location when lat/lng provided', async () => {
      await search('user-1', { query: 'cafe', lat: 37.77, lng: -122.41 })
      expect(mockLookupPlaces).toHaveBeenCalledWith(
        'cafe',
        { lat: 37.77, lng: -122.41 },
        expect.any(Object),
      )
    })

    test('always searches bookmarks regardless of query', async () => {
      await search('user-1', { query: '' })
      expect(mockSearchBookmarks).toHaveBeenCalledWith('user-1', '')
    })

    test('applies maxResults limit across all combined sources', async () => {
      mockCategories(
        Array.from({ length: 5 }, (_, i) => makePreset({ id: `amenity/cat${i}`, name: `Cat ${i}` })),
      )
      mockLookupPlaces.mockResolvedValue(
        Array.from({ length: 5 }, (_, i) => makePlace({ id: `osm/node/${i}` })),
      )
      const resp = await search('user-1', { query: 'test', lat: 0, lng: 0, maxResults: 3 }) as any
      expect(resp.results).toHaveLength(3)
    })

    test('totalCount reflects all results before limit is applied', async () => {
      mockCategories([makePreset()])
      mockLookupPlaces.mockResolvedValue([makePlace(), makePlace({ id: 'osm/node/2' })])
      // Use non-zero lat/lng — lat:0 is falsy and would skip the external place search
      const resp = await search('user-1', { query: 'test', lat: 37.77, lng: -122.41, maxResults: 50 }) as any
      expect(resp.totalCount).toBe(3) // 1 category + 2 places
    })

    test('echoes the query in the response', async () => {
      const resp = await search('user-1', { query: 'library' }) as any
      expect(resp.query).toBe('library')
    })
  })

  describe('search — brands under a street address', () => {
    const brand = (name: string) => ({ brandKey: name, name, locationCount: 3 })

    test('drops fuzzy brand matches when the query starts with a house number', async () => {
      mockLookupPlaces.mockResolvedValue([makePlace({ id: 'pelias/350-5th-ave' })])
      mockGetBrandSuggestions.mockResolvedValue([brand('New York Life'), brand('New York Pizza')])

      const resp = (await search('user-1', { query: '350 5th Ave, New York', lat: 40.75, lng: -73.98 })) as any

      expect(resp.results.map((r: any) => r.id)).toEqual(['pelias/350-5th-ave'])
    })

    test('keeps an exact brand match even when the name starts with a number', async () => {
      mockGetBrandSuggestions.mockResolvedValue([brand('99 Ranch Market')])

      const resp = (await search('user-1', { query: '99 Ranch Market', lat: 37.77, lng: -122.41 })) as any

      expect(resp.results.map((r: any) => r.title)).toEqual(['99 Ranch Market'])
    })

    test('drops fuzzy brand matches for a street name', async () => {
      mockGetBrandSuggestions.mockResolvedValue([brand('2nd STREET')])

      const resp = (await search('user-1', { query: 'Elm Street', lat: 35.22, lng: -80.84 })) as any

      expect(resp.results).toEqual([])
    })

    test('a partial brand match sits below a place named exactly what was typed', async () => {
      mockLookupPlaces.mockResolvedValue([
        makePlace({ id: 'osm/relation/113314', name: { value: 'Austin', sourceId: 'osm', timestamp: '' } }),
        makePlace({ id: 'osm/relation/2', name: { value: 'Austin County', sourceId: 'osm', timestamp: '' } }),
        makePlace({ id: 'osm/way/3', name: { value: 'Austin Tower', sourceId: 'osm', timestamp: '' } }),
      ])
      mockGetBrandSuggestions.mockResolvedValue([brand('Austin Bank')])

      const resp = (await search('user-1', { query: 'austin', lat: 37.77, lng: -122.41 })) as any

      expect(resp.results.map((r: any) => r.title)).toEqual(['Austin', 'Austin County', 'Austin Tower', 'Austin Bank'])
    })

    test('a brand still leads when no place has the typed name', async () => {
      // "starbuks": the locations are named Starbucks, not what was typed.
      mockLookupPlaces.mockResolvedValue([
        makePlace({ id: 'osm/node/1', name: { value: 'Starbucks', sourceId: 'osm', timestamp: '' } }),
        makePlace({ id: 'osm/node/2', name: { value: 'Starbucks', sourceId: 'osm', timestamp: '' } }),
      ])
      mockGetBrandSuggestions.mockResolvedValue([brand('Starbucks')])

      const resp = (await search('user-1', { query: 'starbuks', lat: 35.22, lng: -80.84 })) as any

      expect(resp.results[1].type).toBe('brand')
    })

    test('keeps fuzzy brand matches for ordinary queries', async () => {
      mockGetBrandSuggestions.mockResolvedValue([brand('New York Life')])

      const resp = (await search('user-1', { query: 'new york', lat: 40.75, lng: -73.98 })) as any

      expect(resp.results.map((r: any) => r.title)).toContain('New York Life')
    })
  })

  describe('search — autocomplete format', () => {
    test('returns lightweight results without metadata when autocomplete=true', async () => {
      mockCategories([makePreset()])
      const resp = await search('user-1', { query: 'cafe', autocomplete: true }) as any
      expect(resp.results[0]).toHaveProperty('id')
      expect(resp.results[0]).toHaveProperty('type')
      // Autocomplete results strip the metadata.place / metadata.category wrapper
      expect((resp.results[0] as any).metadata).toBeUndefined()
    })

    test('includes category metadata (tags) in autocomplete category results', async () => {
      mockCategories([makePreset({ tags: { amenity: 'cafe' } })])
      const resp = await search('user-1', { query: 'cafe', autocomplete: true }) as any
      expect(resp.results[0].category?.tags).toEqual({ amenity: 'cafe' })
    })

    test('includes lat/lng coordinates in autocomplete place results', async () => {
      mockLookupPlaces.mockResolvedValue([makePlace()])
      const resp = await search('user-1', { query: 'test', lat: 37.77, lng: -122.41, autocomplete: true }) as any
      const placeResult = resp.results.find((r: any) => r.type === 'place')
      expect(placeResult?.lat).toBe(37.77)
      expect(placeResult?.lng).toBe(-122.41)
    })
  })

  describe('search — bookmark results', () => {
    test('includes bookmark results with type "bookmark"', async () => {
      mockSearchBookmarks.mockResolvedValue([
        makeBookmark({
          id: 'bm-1', name: 'Home', frequentType: 'home',
          lat: 37.77, lng: -122.41, icon: 'Home', iconColor: '#ff0000',
        }),
      ])
      const resp = await search('user-1', { query: 'home' }) as any
      const bm = resp.results.find((r: any) => r.type === 'bookmark')
      expect(bm).toBeDefined()
      expect(bm.title).toBe('Home')
    })

    test('uses preset icon for home/work/school bookmarks', async () => {
      mockSearchBookmarks.mockResolvedValue([
        makeBookmark({
          id: 'bm-1', name: 'My Office', frequentType: 'work',
          lat: 0, lng: 0, icon: 'star', iconColor: '#000',
        }),
      ])
      const resp = await search('user-1', { query: 'work' }) as any
      const bm = resp.results.find((r: any) => r.type === 'bookmark')
      expect(bm.icon).toBe('Building')
    })

    test('sets description to capitalized preset type for preset bookmarks', async () => {
      mockSearchBookmarks.mockResolvedValue([
        makeBookmark({
          id: 'bm-1', name: 'Our House', frequentType: 'home',
          lat: 0, lng: 0, icon: 'Home', iconColor: '#000',
        }),
      ])
      const resp = await search('user-1', { query: 'home' }) as any
      const bm = resp.results.find((r: any) => r.type === 'bookmark')
      expect(bm.description).toBe('Home')
    })

    test('uses "Bookmarked • address" description for non-preset bookmarks', async () => {
      mockSearchBookmarks.mockResolvedValue([
        makeBookmark({
          id: 'bm-1', name: 'Coffee Shop', frequentType: null,
          lat: 0, lng: 0, icon: 'star', iconColor: '#000',
          address: '42 Oak St',
        }),
      ])
      const resp = await search('user-1', { query: 'coffee' }) as any
      const bm = resp.results.find((r: any) => r.type === 'bookmark')
      expect(bm.description).toBe('Bookmarked • 42 Oak St')
    })
  })

  // ── derivePresetFilter / searchByCategory ──────────────────────────────────

  describe('searchByCategory — preset ID derivation', () => {
    const bounds = { north: 37.78, south: 37.77, east: -122.41, west: -122.42 }

    const setupCapability = () => {
      const mockCapability = {
        searchByCategory: mock(() => Promise.resolve([])),
      }
      mockGetConfiguredIntegrations.mockReturnValue([{ id: 'test-integration' }])
      mockGetCachedIntegration.mockReturnValue({
        integrationId: 'barrelman',
        capabilities: { searchCategory: mockCapability },
      })
      return mockCapability
    }

    test('top-level preset: passes same ID with no filterTags', async () => {
      const cap = setupCapability()
      // getCategoryById returns the preset (but result unused for top-level)
      mockGetCategoryById.mockReturnValue({ tags: { amenity: 'restaurant' } })

      await searchByCategory('amenity/restaurant', { bounds })

      expect(cap.searchByCategory).toHaveBeenCalledWith(
        ['amenity/restaurant'],
        bounds,
        expect.objectContaining({ filterTags: undefined }),
      )
    })

    test('sub-preset: browses its primary tag, filtered on the rest', async () => {
      const cap = setupCapability()
      mockGetCategoryById.mockReturnValue({ tags: { amenity: 'restaurant', cuisine: 'pizza' } })

      await searchByCategory('amenity/restaurant/pizza', { bounds })

      expect(cap.searchByCategory).toHaveBeenCalledWith(
        ['amenity/restaurant'],
        bounds,
        expect.objectContaining({ filterTags: { cuisine: 'pizza' } }),
      )
    })

    test('sub-preset with multiple diff tags passes all extra tags', async () => {
      const cap = setupCapability()
      mockGetCategoryById.mockReturnValue({ tags: { amenity: 'restaurant', cuisine: 'sushi', delivery: 'yes' } })

      await searchByCategory('amenity/restaurant/sushi', { bounds })

      const filterTags = (cap.searchByCategory.mock.calls[0] as any)[2].filterTags
      expect(filterTags).toMatchObject({ cuisine: 'sushi', delivery: 'yes' })
    })

    test('attribute preset: browses on tags with no category', async () => {
      const cap = setupCapability()
      mockGetCategoryById.mockReturnValue({ tags: { internet_access: 'wlan' } })

      await searchByCategory('internet_access/wlan', { bounds })

      expect(cap.searchByCategory).toHaveBeenCalledWith(
        [],
        bounds,
        expect.objectContaining({ filterTags: { internet_access: 'wlan' } }),
      )
    })

    test('attribute preset with only wildcard tags keeps the category path', async () => {
      const cap = setupCapability()
      mockGetCategoryById.mockReturnValue({ tags: { internet_access: '*' } })

      await searchByCategory('internet_access', { bounds })

      expect(cap.searchByCategory).toHaveBeenCalledWith(
        ['internet_access'],
        bounds,
        expect.objectContaining({ filterTags: undefined }),
      )
    })

    test('preset with tag sets: one tag-only browse per set', async () => {
      const cap = setupCapability()
      mockGetCategoryById.mockReturnValue({
        tags: { outdoor_seating: 'yes' },
        tagSets: [{ outdoor_seating: 'yes' }, { outdoor_seating: 'garden' }],
      })

      await searchByCategory('outdoor_seating/yes', { bounds, limit: 10 })

      const calls = cap.searchByCategory.mock.calls as any[]
      expect(calls.map((c) => [c[0], c[2].filterTags])).toEqual([
        [[], { outdoor_seating: 'yes' }],
        [[], { outdoor_seating: 'garden' }],
      ])
    })

    test('preset whose id differs from its tags browses the tag value', async () => {
      const cap = setupCapability()
      mockGetCategoryById.mockReturnValue({ tags: { amenity: 'recycling', recycling_type: 'container' } })

      await searchByCategory('amenity/recycling_container', { bounds })

      expect(cap.searchByCategory).toHaveBeenCalledWith(
        ['amenity/recycling'],
        bounds,
        expect.objectContaining({ filterTags: { recycling_type: 'container' } }),
      )
    })

    describe('groups', () => {
      const presets = require('@openstreetmap/id-tagging-schema/dist/presets.min.json')
      const browses = (cap: ReturnType<typeof setupCapability>) =>
        (cap.searchByCategory.mock.calls as any[]).map((c) => [c[0], c[2].filterTags])

      beforeEach(() => {
        mockGetCategoryById.mockImplementation((id: string) => presets[id] ?? null)
      })

      test('restrooms browse toilets and places tagged toilets=yes', async () => {
        const cap = setupCapability()
        await searchByCategory('group/restrooms', { bounds })
        expect(browses(cap)).toEqual([
          [['amenity/toilets'], undefined],
          [[], { toilets: 'yes' }],
        ])
      })

      test('members sharing a tag filter share one browse', async () => {
        const cap = setupCapability()
        await searchByCategory('group/seating', { bounds })
        expect(browses(cap)).toEqual([
          [[
            'amenity/bench', 'leisure/picnic_table', 'tourism/picnic_site',
            'leisure/outdoor_seating', 'leisure/bleachers', 'amenity/lounger',
          ], undefined],
          [['amenity/shelter'], { shelter_type: 'picnic_shelter' }],
        ])
      })

      test('ATMs browse dedicated machines and places tagged atm=yes', async () => {
        const cap = setupCapability()
        await searchByCategory('group/atms', { bounds })
        expect(browses(cap)).toEqual([
          [['amenity/atm'], undefined],
          [[], { atm: 'yes' }],
        ])
      })

      test('a raw tag set on a primary key browses it as a category', async () => {
        const cap = setupCapability()
        await searchByCategory('group/pizza', { bounds })
        expect(browses(cap)).toEqual([[['cuisine/pizza'], undefined]])
      })

      test('food browses restaurants, fast food and food courts together', async () => {
        const cap = setupCapability()
        await searchByCategory('group/food', { bounds })
        expect(browses(cap)).toEqual([
          [['amenity/restaurant', 'amenity/fast_food', 'amenity/food_court'], undefined],
        ])
      })

      test.each(PLACE_GROUPS.map((g) => g.id))('%s fans out to at most 3 browses', (id) => {
        expect(presetBrowseFilters(id).length).toBeLessThanOrEqual(3)
      })
    })

    test('preset with tag sets: merges nearest-first, dedupes, and pages', async () => {
      const at = (id: string, lat: number) =>
        makePlace({ id, geometry: { value: { type: 'point', center: { lat, lng: -122.415 } } } })
      const cap = setupCapability()
      cap.searchByCategory
        .mockResolvedValueOnce([at('near', 37.7751), at('far', 37.79)] as any)
        .mockResolvedValueOnce([at('mid', 37.778), at('near', 37.7751)] as any)
      mockGetCategoryById.mockReturnValue({
        tags: { outdoor_seating: 'yes' },
        tagSets: [{ outdoor_seating: 'yes' }, { outdoor_seating: 'garden' }],
      })

      const page = await searchByCategory('outdoor_seating/yes', { bounds, limit: 2, offset: 1 })

      expect(page.map((p) => p.id)).toEqual(['mid', 'far'])
      for (const call of cap.searchByCategory.mock.calls as any[]) {
        expect(call[2]).toMatchObject({ limit: 6, offset: 0 })
      }
    })

    test('tag-only browse drops roads, routes and unnamed features', async () => {
      const cap = setupCapability()
      cap.searchByCategory.mockResolvedValueOnce([
        makePlace({ id: 'footway', tags: { highway: 'footway', wheelchair: 'yes' } }),
        makePlace({ id: 'line', tags: { type: 'route', opening_hours: '24/7' } }),
        makePlace({ id: 'gate', name: { value: null }, tags: { barrier: 'gate' } }),
        makePlace({ id: 'cafe', tags: { amenity: 'cafe', wheelchair: 'yes' } }),
      ] as any)
      mockGetCategoryById.mockReturnValue({ tags: { wheelchair: 'yes' } })

      const places = await searchByCategory('wheelchair/yes', { bounds })

      expect(places.map((p) => p.id)).toEqual(['cafe'])
    })

    test('returns empty array when no integration is configured', async () => {
      mockGetConfiguredIntegrations.mockReturnValue([])
      expect(await searchByCategory('amenity/cafe', { bounds })).toEqual([])
    })

    test('returns empty array when presetId is empty', async () => {
      expect(await searchByCategory('', { bounds })).toEqual([])
    })
  })

  describe('searchAlongRoute', () => {
    const presets = require('@openstreetmap/id-tagging-schema/dist/presets.min.json')
    const route = { type: 'LineString' as const, coordinates: [[0, 0], [0.02, 0]] }

    const setupCapability = () => {
      const capability = { searchAlongRoute: mock((_route: any, _options: any) => Promise.resolve([] as any[])) }
      mockGetConfiguredIntegrations.mockReturnValue([{ id: 'test-integration' }])
      mockGetCachedIntegration.mockReturnValue({
        integrationId: 'barrelman',
        capabilities: { searchAlongRoute: capability },
      })
      return capability
    }
    const requests = (cap: ReturnType<typeof setupCapability>) =>
      cap.searchAlongRoute.mock.calls.map((c) => [c[1].categories, c[1].tags])

    beforeEach(() => {
      mockGetCategoryById.mockImplementation((id: string) => presets[id] ?? null)
    })

    test('a preset is one corridor search on its category', async () => {
      const cap = setupCapability()
      await searchAlongRoute(route, { categories: ['amenity/fuel'], buffer: 2000 })
      expect(requests(cap)).toEqual([[['amenity/fuel'], undefined]])
      expect(cap.searchAlongRoute.mock.calls[0][1]).toMatchObject({ buffer: 2000 })
    })

    test('a group searches each of its members', async () => {
      const cap = setupCapability()
      await searchAlongRoute(route, { categories: ['group/food'] })
      expect(requests(cap)).toEqual([
        [['amenity/restaurant', 'amenity/fast_food', 'amenity/food_court'], undefined],
      ])
    })

    test('a group with raw tag sets searches them on tags alone and merges', async () => {
      const cap = setupCapability()
      cap.searchAlongRoute
        .mockResolvedValueOnce([makePlace({ id: 'toilets', tags: { amenity: 'toilets' } })])
        .mockResolvedValueOnce([
          makePlace({ id: 'cafe', tags: { amenity: 'cafe', toilets: 'yes' } }),
          makePlace({ id: 'path', tags: { highway: 'footway', toilets: 'yes' } }),
          makePlace({ id: 'toilets', tags: { amenity: 'toilets', toilets: 'yes' } }),
        ])

      const places = await searchAlongRoute(route, { categories: ['group/restrooms'], limit: 10 })

      expect(requests(cap)).toEqual([
        [['amenity/toilets'], undefined],
        [undefined, { toilets: 'yes' }],
      ])
      expect(places.map((p) => p.id)).toEqual(['toilets', 'cafe'])
    })

    test('a free-text search passes straight through', async () => {
      const cap = setupCapability()
      await searchAlongRoute(route, { query: 'tacos' })
      expect(cap.searchAlongRoute.mock.calls[0][1]).toMatchObject({ query: 'tacos', categories: undefined })
    })
  })
})
