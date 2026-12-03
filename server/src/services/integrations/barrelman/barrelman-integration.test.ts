import { describe, test, expect, beforeEach, mock } from 'bun:test'
import { createAxiosMock } from '../../../test/axios-mock'
import type { BarrelmanIntegration as BarrelmanIntegrationClass } from './barrelman-integration'

// ── Axios mock ────────────────────────────────────────────────────────────────
// Barrelman routes its calls through pooled `axios.create()` instances built at
// module load, so the mock has to cover `create` *and* be installed before the
// integration is evaluated. A static import wouldn't work: ESM hoists it above
// this call, the pool would capture real axios, and every test would hit the
// network. Hence the dynamic import below.
const http = createAxiosMock()
mock.module('axios', () => http.module)

const mockAxiosGet = http.get
const mockAxiosPost = http.post

const { BarrelmanIntegration } = await import('./barrelman-integration')
const { initialization } = await import('../../../lib/i18n/translate')

// ── Test fixtures ─────────────────────────────────────────────────────────────

/** Minimal valid Barrelman API result for a node */
const baseResult = {
  id: 'node/123456',
  osm_type: 'node',
  osm_id: 123456,
  name: 'Test Place',
  tags: {},
  geom_type: 'point',
  geometry: { type: 'Point', coordinates: [-122.4194, 37.7749] },
}

describe('BarrelmanIntegration', () => {
  let integration: BarrelmanIntegrationClass

  beforeEach(() => {
    integration = new BarrelmanIntegration()
    integration.initialize({ host: 'http://localhost:3100' })
    mockAxiosGet.mockClear()
    mockAxiosPost.mockClear()
  })

  describe('speech capability', () => {
    test('discovers voices using the instance credential and forwards cancellation', async () => {
      integration.initialize({ host: 'http://barrelman.test/', apiKey: 'service-key' })
      const signal = new AbortController().signal
      mockAxiosGet.mockResolvedValueOnce({ data: { voices: [], inflection: false } })
      await integration.capabilities.tts.getCatalog(signal)
      expect(mockAxiosGet).toHaveBeenCalledWith('http://barrelman.test/speech', expect.objectContaining({
        headers: expect.objectContaining({ Authorization: 'Bearer service-key' }), signal,
      }))
    })
    test('forwards speech controls and returns bounded audio bytes', async () => {
      const request = { text: 'Turn left', language: 'en-US', voice: 'af_heart', rate: 1.25 }
      mockAxiosPost.mockResolvedValueOnce({ data: new Uint8Array([1, 2, 3]).buffer, headers: { 'content-type': 'audio/mpeg' } })
      expect(await integration.capabilities.tts.synthesize(request)).toEqual(new Uint8Array([1, 2, 3]))
      expect(mockAxiosPost).toHaveBeenCalledWith('http://localhost:3100/speech', request, expect.objectContaining({ responseType: 'arraybuffer', maxContentLength: 2097152 }))
    })
  })

  // ── Lifecycle ─────────────────────────────────────────────────────────────

  describe('validateConfig', () => {
    test('returns true when host is provided', () => {
      expect(integration.validateConfig({ host: 'http://api.example.com' })).toBe(true)
    })

    test('returns false when host is empty string', () => {
      expect(integration.validateConfig({ host: '' })).toBe(false)
    })

    test('returns false when host is missing', () => {
      expect(integration.validateConfig({} as any)).toBe(false)
    })
  })

  describe('testConnection', () => {
    test('calls /health/auth (not /health) so bad keys surface', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: { status: 'ok', authenticated: true } })
      await integration.testConnection({ host: 'http://api.example.com' })
      expect(mockAxiosGet.mock.calls[0][0]).toBe('http://api.example.com/health/auth')
    })

    test('sends Bearer Authorization when apiKey is configured', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: { status: 'ok', authenticated: true } })
      await integration.testConnection({ host: 'http://api.example.com', apiKey: 'secret' })
      const [, config] = mockAxiosGet.mock.calls[0]
      expect(config.headers.Authorization).toBe('Bearer secret')
    })

    test('omits Authorization header when no apiKey (dev mode)', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: { status: 'ok', authenticated: true } })
      await integration.testConnection({ host: 'http://api.example.com' })
      const [, config] = mockAxiosGet.mock.calls[0]
      expect(config.headers.Authorization).toBeUndefined()
    })

    test('succeeds when endpoint returns { status: "ok" }', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: { status: 'ok', authenticated: true } })
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(true)
    })

    test('succeeds when degraded — an optional subsystem down is not an outage', async () => {
      // A stale MOTIS realtime feed reports `degraded`. Failing here would throw
      // out of initializeWithTest and leave Barrelman uncached, taking search,
      // place detail and geocoding down with transit.
      mockAxiosGet.mockResolvedValueOnce({
        data: { status: 'degraded', database: 'connected', motis: 'unavailable' },
      })
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(true)
    })

    test('stays connected when rate-limited — a 429 lifts on its own', async () => {
      // A throttled health check at boot used to fail the test, leaving
      // Barrelman uncached: every tile answered 501 and search, transit and
      // routing went dark until a retry happened to land after the limit.
      const err: any = new Error('Request failed with status code 429')
      err.response = { status: 429, headers: { 'retry-after': '496' } }
      mockAxiosGet.mockRejectedValueOnce(err)
      const result = await integration.testConnection({ host: 'http://api.example.com', apiKey: 'k' })
      expect(result.success).toBe(true)
      expect(result.message).toContain('rate-limiting')
    })

    test('still fails when Barrelman cannot be reached at all', async () => {
      mockAxiosGet.mockRejectedValueOnce(new Error('connect ECONNREFUSED'))
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(false)
      expect(result.message).toContain('ECONNREFUSED')
    })

    test('fails when the status is error — the database is down', async () => {
      mockAxiosGet.mockResolvedValueOnce({
        data: { status: 'error', database: 'disconnected' },
      })
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(false)
      expect(result.message).toContain('error')
    })

    test('fails when the response carries no status at all', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: {} })
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(false)
      expect(result.message).toBeDefined()
    })

    test('allows enough time for the health probe to reach MOTIS', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: { status: 'ok' } })
      await integration.testConnection({ host: 'http://api.example.com' })
      const [, config] = mockAxiosGet.mock.calls[0]
      expect(config.timeout).toBeGreaterThanOrEqual(10_000)
    })

    test('fails immediately when config has no host', async () => {
      const result = await integration.testConnection({ host: '' })
      expect(result.success).toBe(false)
      expect(result.message).toContain('Host is required')
      // Should not even make a network request
      expect(mockAxiosGet).not.toHaveBeenCalled()
    })

    test('reports "Invalid API key" on 401 when apiKey was provided', async () => {
      const err: any = new Error('Request failed')
      err.response = { status: 401 }
      mockAxiosGet.mockRejectedValueOnce(err)
      const result = await integration.testConnection({
        host: 'http://api.example.com',
        apiKey: 'wrong',
      })
      expect(result.success).toBe(false)
      expect(result.message).toBe('Invalid API key')
    })

    test('reports "API key required" on 401 when apiKey was missing', async () => {
      const err: any = new Error('Request failed')
      err.response = { status: 401 }
      mockAxiosGet.mockRejectedValueOnce(err)
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(false)
      expect(result.message).toBe('API key required')
    })

    test('fails gracefully on network error', async () => {
      mockAxiosGet.mockRejectedValueOnce(new Error('ECONNREFUSED'))
      const result = await integration.testConnection({ host: 'http://api.example.com' })
      expect(result.success).toBe(false)
      expect(result.message).toContain('Connection failed')
    })
  })

  describe('getAutocomplete — proximity', () => {
    const codeHit = (i: number) => ({ ...baseResult, id: `way/${i}`, name: `Far ${i}`, text_rank: 0.98, distance_m: 2_000_000 + i })
    const nearHit = { ...baseResult, id: 'relation/3005307', name: 'Central Park', text_rank: 1.5, distance_m: 3353 }

    test('forwards the position and fetches a wider pool than it returns', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.getAutocomplete('central park', 40.7549, -73.984, { limit: 5 })
      expect(mockAxiosPost.mock.calls[0][1]).toMatchObject({ lat: 40.7549, lng: -73.984, limit: 15, autocomplete: true })
    })

    test('a nearby match beats distant pinned codes and survives the cap', async () => {
      const codes = Array.from({ length: 5 }, (_, i) => codeHit(i))
      mockAxiosPost.mockResolvedValueOnce({ data: [...codes, nearHit] })
      const places = await integration.getAutocomplete('central park', 40.7549, -73.984, { limit: 5 })
      expect(places).toHaveLength(5)
      expect(places[0].name?.value).toBe('Central Park')
    })
  })

  // ── Place adaptation ───────────────────────────────────────────────────────

  describe('adaptPlace — IDs and metadata', () => {
    test('prefixes id with "osm/" namespace', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.id).toBe('osm/node/123456')
    })

    test('stores raw OSM id in externalIds["osm"]', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.externalIds['osm']).toBe('node/123456')
    })

    test('maps name to attributed value', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [{ ...baseResult, name: 'Central Library' }] })
      const [place] = await integration.searchPlaces('library')
      expect(place.name?.value).toBe('Central Library')
    })

    test('sets name value to null when name is absent', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [{ ...baseResult, name: null }] })
      const [place] = await integration.searchPlaces('test')
      expect(place.name?.value).toBeNull()
    })

    test('builds OSM source URL for nodes', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.sources[0].url).toBe('https://www.openstreetmap.org/node/123456')
    })

    test('builds OSM source URL for ways', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [{ ...baseResult, id: 'way/789', osm_id: 789 }] })
      const [place] = await integration.searchPlaces('test')
      expect(place.sources[0].url).toBe('https://www.openstreetmap.org/way/789')
    })

    test('includes raw OSM tags on the place', async () => {
      const tags = { amenity: 'cafe', cuisine: 'coffee_shop' }
      mockAxiosPost.mockResolvedValueOnce({ data: [{ ...baseResult, tags }] })
      const [place] = await integration.searchPlaces('test')
      expect(place.tags).toMatchObject(tags)
    })

    test('returns empty array when API returns no results', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      expect(await integration.searchPlaces('nothing')).toEqual([])
    })

    test('carries imported reviews, their photos and a Mangrove credit', async () => {
      const reviews = {
        rating: 90, count: 1, ratedCount: 1,
        items: [{
          id: 'sig-1', source: 'mangrove', rating: 90, text: 'Lovely', author: 'ana', language: null,
          license: 'CC-BY-4.0', images: [{ src: 'https://files.mangrove.reviews/a', label: null }],
          createdAt: '2026-11-01T00:00:00.000Z', updatedAt: '2026-11-01T00:00:00.000Z',
        }],
      }
      mockAxiosPost.mockResolvedValueOnce({ data: [{ ...baseResult, name: 'Cafe', reviews }] })
      const [place] = await integration.searchPlaces('cafe')
      expect(place.reviews?.map((r) => r.value.text)).toEqual(['Lovely'])
      expect(place.ratings?.rating.value).toBe(0.9)
      expect(place.photos.map((p) => p.value.url)).toEqual(['https://files.mangrove.reviews/a'])
      expect(place.sources.map((s) => s.id)).toEqual(['osm', 'mangrove'])
    })
  })

  describe('adaptPlace — geometry', () => {
    test('maps centroid coordinates to point geometry', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      const geom = place.geometry?.value
      expect(geom?.type).toBe('point')
      expect(geom?.center.lng).toBeCloseTo(-122.4194)
      expect(geom?.center.lat).toBeCloseTo(37.7749)
    })

    test('maps Polygon full_geometry to area type with nodes and bounds', async () => {
      const polyResult = {
        ...baseResult,
        id: 'way/789', osm_id: 789,
        geom_type: 'area',
        full_geometry: {
          type: 'Polygon',
          coordinates: [
            [
              [-122.42, 37.77], [-122.41, 37.77],
              [-122.41, 37.78], [-122.42, 37.78],
              [-122.42, 37.77],
            ],
          ],
        },
      }
      mockAxiosPost.mockResolvedValueOnce({ data: [polyResult] })
      const [place] = await integration.searchPlaces('test')
      const geom = place.geometry?.value
      expect(geom?.type).toBe('polygon')
      expect(geom?.nodes).toHaveLength(5)
      expect(geom?.bounds?.minLng).toBeCloseTo(-122.42)
      expect(geom?.bounds?.maxLng).toBeCloseTo(-122.41)
      expect(geom?.bounds?.minLat).toBeCloseTo(37.77)
      expect(geom?.bounds?.maxLat).toBeCloseTo(37.78)
    })

    test('maps LineString full_geometry to linestring type', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          geom_type: 'line',
          full_geometry: {
            type: 'LineString',
            coordinates: [[-122.42, 37.77], [-122.41, 37.78], [-122.40, 37.79]],
          },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      const geom = place.geometry?.value
      expect(geom?.type).toBe('linestring')
      expect(geom?.nodes).toHaveLength(3)
    })

    test('maps MultiPolygon full_geometry to multipolygon type', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          geom_type: 'area',
          full_geometry: {
            type: 'MultiPolygon',
            coordinates: [
              [[[-122.42, 37.77], [-122.41, 37.77], [-122.41, 37.78], [-122.42, 37.77]]],
              [[[-122.40, 37.75], [-122.39, 37.75], [-122.39, 37.76], [-122.40, 37.75]]],
            ],
          },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      const geom = place.geometry?.value
      expect(geom?.type).toBe('multipolygon')
      expect(geom?.polygons).toHaveLength(2)
    })

    test('computes bounds from MultiLineString coordinates', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          geom_type: 'line',
          full_geometry: {
            type: 'MultiLineString',
            coordinates: [
              [[-122.42, 37.77], [-122.41, 37.78]],
              [[-122.40, 37.75], [-122.39, 37.76]],
            ],
          },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      const geom = place.geometry?.value
      expect(geom?.type).toBe('linestring')
      expect(geom?.bounds?.minLng).toBeCloseTo(-122.42)
      expect(geom?.bounds?.maxLat).toBeCloseTo(37.78)
    })
  })

  describe('adaptPlace — address', () => {
    test('constructs street1 from housenumber + street', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{ ...baseResult, address: { housenumber: '100', street: 'Main St' } }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.address?.value.street1).toBe('100 Main St')
    })

    test('uses street alone when housenumber is missing', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{ ...baseResult, address: { street: 'Oak Avenue', city: 'Portland' } }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.address?.value.street1).toBe('Oak Avenue')
    })

    test('maps all address components', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          address: {
            housenumber: '100', street: 'Main St',
            city: 'Springfield', state: 'IL',
            postcode: '62701', country: 'US',
          },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      const addr = place.address?.value
      expect(addr?.locality).toBe('Springfield')
      expect(addr?.region).toBe('IL')
      expect(addr?.postalCode).toBe('62701')
      expect(addr?.country).toBe('US')
    })

    test('sets address to null when not provided', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.address).toBeNull()
    })
  })

  describe('adaptPlace — place type', () => {
    test('a city boundary is a City, with its state to tell namesakes apart', async () => {
      await initialization
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          id: 'relation/177415', name: 'Charlotte', geom_type: 'area', categories: [],
          tags: { name: 'Charlotte', boundary: 'administrative', admin_level: '8', border_type: 'city' },
          address: { state: 'NC' },
        }],
      })
      const [place] = await integration.searchPlaces('charlotte')
      expect(place.placeType?.value).toBe('City')
      expect(place.address?.value.region).toBe('NC')
    })

    test('a Pelias postal code is a Postal code, not an Address', async () => {
      await initialization
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          id: 'pelias/whosonfirst:postalcode:554711231', name: '28211', categories: ['pelias/postalcode'],
          tags: { 'addr:city': 'Charlotte', 'addr:state': 'NC', 'addr:postcode': '28211' },
          address: { city: 'Charlotte', state: 'NC', postcode: '28211' },
        }],
      })
      const [place] = await integration.searchPlaces('28211')
      expect(place.placeType?.value).toBe('Postal code')
    })
  })

  describe('adaptPlace — contact info', () => {
    test('extracts the first phone number', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{ ...baseResult, phones: ['+1-800-555-0100', '+1-800-555-0101'] }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.contactInfo.phone?.value).toBe('+1-800-555-0100')
    })

    test('sets phone to null when no phones', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.contactInfo.phone).toBeNull()
    })

    test('extracts primary website', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{ ...baseResult, websites: ['https://example.com', 'https://alt.example.com'] }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.contactInfo.website?.value).toBe('https://example.com')
    })

    test('merges website:* sub-tag URLs into websites list', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          websites: ['https://example.com'],
          tags: {
            'website:menu': 'https://example.com/menu',
            'website:reservations': 'https://booking.example.com',
          },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      const all = place.contactInfo.websites?.value
      expect(all).toContain('https://example.com')
      expect(all).toContain('https://example.com/menu')
      expect(all).toContain('https://booking.example.com')
    })

    test('deduplicates website:* URLs already present in primary list', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          websites: ['https://example.com'],
          tags: { 'website:main': 'https://example.com' },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.contactInfo.websites?.value).toHaveLength(1)
    })

    test('ignores website:* tags that are not HTTP/HTTPS URLs', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{
          ...baseResult,
          websites: [],
          tags: { 'website:facebook': 'not-a-url', 'website:menu': 'https://example.com/menu' },
        }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.contactInfo.websites?.value).toEqual(['https://example.com/menu'])
    })

    test('sets website and websites to null when no URLs anywhere', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.contactInfo.website).toBeNull()
      expect(place.contactInfo.websites).toBeNull()
    })
  })

  describe('adaptPlace — opening hours', () => {
    test('parses opening hours from OSM hours string', async () => {
      mockAxiosPost.mockResolvedValueOnce({
        data: [{ ...baseResult, hours: 'Mo-Fr 09:00-17:00', tags: {} }],
      })
      const [place] = await integration.searchPlaces('test')
      expect(place.openingHours).not.toBeNull()
      expect(place.openingHours?.value).toBeDefined()
    })

    test('sets openingHours to null when hours are not provided', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const [place] = await integration.searchPlaces('test')
      expect(place.openingHours).toBeNull()
    })
  })

  // ── Place summary ─────────────────────────────────────────────────────────

  describe('buildPlaceSummary', () => {
    const withTags = async (tags: Record<string, string>) => {
      mockAxiosPost.mockResolvedValueOnce({ data: [{ ...baseResult, tags }] })
      const [place] = await integration.searchPlaces('test')
      return place.summary
    }

    describe('bicycle_parking', () => {
      test('shows "Indoors" when indoor=yes', async () => {
        expect(await withTags({ amenity: 'bicycle_parking', indoor: 'yes' })).toContain('Indoors')
      })

      test('shows "Covered" when covered=yes', async () => {
        expect(await withTags({ amenity: 'bicycle_parking', covered: 'yes' })).toContain('Covered')
      })

      test('shows plural capacity', async () => {
        expect(await withTags({ amenity: 'bicycle_parking', capacity: '10' })).toContain('10 bicycles')
      })

      test('shows singular capacity', async () => {
        expect(await withTags({ amenity: 'bicycle_parking', capacity: '1' })).toContain('1 bicycle')
      })
    })

    describe('parking', () => {
      test('shows "Paid" when fee=yes', async () => {
        expect(await withTags({ amenity: 'parking', fee: 'yes' })).toContain('Paid')
      })

      test('shows "Free" when fee=no', async () => {
        expect(await withTags({ amenity: 'parking', fee: 'no' })).toContain('Free')
      })

      test('shows space count', async () => {
        expect(await withTags({ amenity: 'parking', capacity: '50' })).toContain('50 spaces')
      })

      test('shows max stay limit', async () => {
        expect(await withTags({ amenity: 'parking', maxstay: '2 hours' })).toContain('Max 2 hours')
      })
    })

    describe('toilets', () => {
      test('shows "Free" when fee=no', async () => {
        expect(await withTags({ amenity: 'toilets', fee: 'no' })).toContain('Free')
      })

      test('shows "Fee required" when fee=yes', async () => {
        expect(await withTags({ amenity: 'toilets', fee: 'yes' })).toContain('Fee required')
      })

      test('shows "Accessible" when wheelchair=yes', async () => {
        expect(await withTags({ amenity: 'toilets', wheelchair: 'yes' })).toContain('Accessible')
      })

      test('shows "Baby changing" when changing_table=yes', async () => {
        expect(await withTags({ amenity: 'toilets', changing_table: 'yes' })).toContain('Baby changing')
      })
    })

    describe('food & drink', () => {
      test('shows formatted cuisine (coffee_shop → Coffee Shop)', async () => {
        expect(await withTags({ amenity: 'cafe', cuisine: 'coffee_shop' })).toContain('Coffee Shop')
      })

      test('shows only first cuisine when multiple are listed', async () => {
        const summary = await withTags({ amenity: 'cafe', cuisine: 'coffee_shop;sandwich' })
        expect(summary).toContain('Coffee Shop')
        expect(summary).not.toContain('Sandwich')
      })

      test('shows "Outdoor seating" when outdoor_seating=yes', async () => {
        expect(await withTags({ amenity: 'restaurant', outdoor_seating: 'yes' })).toContain('Outdoor seating')
      })

      test('shows "Delivery" when delivery=yes', async () => {
        expect(await withTags({ amenity: 'fast_food', delivery: 'yes' })).toContain('Delivery')
      })
    })

    describe('fuel station', () => {
      test('shows available fuel types', async () => {
        const summary = await withTags({ amenity: 'fuel', 'fuel:diesel': 'yes', 'fuel:octane_87': 'yes' })
        expect(summary).toContain('Diesel')
        expect(summary).toContain('Regular')
      })

      test('shows EV when fuel:electric=yes', async () => {
        expect(await withTags({ amenity: 'fuel', 'fuel:electric': 'yes' })).toContain('EV')
      })
    })

    describe('charging station', () => {
      test('shows point count', async () => {
        expect(await withTags({ amenity: 'charging_station', capacity: '4' })).toContain('4 points')
      })

      test('shows "Free" when fee=no', async () => {
        expect(await withTags({ amenity: 'charging_station', fee: 'no' })).toContain('Free')
      })
    })

    describe('hotel', () => {
      test('shows star rating', async () => {
        expect(await withTags({ tourism: 'hotel', stars: '4' })).toContain('4★')
      })

      test('shows room count', async () => {
        expect(await withTags({ tourism: 'hotel', rooms: '120' })).toContain('120 rooms')
      })
    })

    describe('drinking water', () => {
      test('shows "Seasonal" when seasonal=yes', async () => {
        expect(await withTags({ amenity: 'drinking_water', seasonal: 'yes' })).toContain('Seasonal')
      })

      test('shows "Bottle fill" when bottle=yes', async () => {
        expect(await withTags({ amenity: 'drinking_water', bottle: 'yes' })).toContain('Bottle fill')
      })
    })

    test('returns null for places with no relevant summary tags', async () => {
      expect(await withTags({ amenity: 'bench' })).toBeNull()
    })

    test('returns null for places with empty tags', async () => {
      expect(await withTags({})).toBeNull()
    })
  })

  // ── HTTP request parameters ────────────────────────────────────────────────

  describe('searchPlaces', () => {
    test('POSTs to /search with semantic=true and passes radius through', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchPlaces('coffee', 37.7749, -122.4194, { radius: 1000, limit: 10 })

      expect(mockAxiosPost).toHaveBeenCalledWith(
        'http://localhost:3100/search',
        // Radius is passed as a hint; Barrelman uses proximity re-rank, not hard spatial filter
        expect.objectContaining({ query: 'coffee', lat: 37.7749, lng: -122.4194, radius: 1000, limit: 30, semantic: true }),
        expect.any(Object),
      )
    })

    test('fetches a pool of three times the default 20 results', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchPlaces('test')
      expect(mockAxiosPost).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ limit: 60 }),
        expect.any(Object),
      )
    })
  })

  describe('getAutocomplete', () => {
    test('POSTs to /search with semantic=false and autocomplete=true', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.getAutocomplete('lib', 37.7749, -122.4194)

      expect(mockAxiosPost).toHaveBeenCalledWith(
        'http://localhost:3100/search',
        expect.objectContaining({ query: 'lib', semantic: false, autocomplete: true }),
        expect.any(Object),
      )
    })

    test('fetches a pool of three times the default 10 results', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.getAutocomplete('test')
      expect(mockAxiosPost).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ limit: 30 }),
        expect.any(Object),
      )
    })

    test('passes caller radius through without modification', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.getAutocomplete('test', 37.7749, -122.4194, { radius: 5000 })
      expect(mockAxiosPost).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ radius: 5000 }),
        expect.any(Object),
      )
    })
  })

  describe('searchByCategory', () => {
    const bounds = { north: 37.78, south: 37.77, east: -122.41, west: -122.42 }

    test('POSTs to /search with categories array', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchByCategory(['amenity/cafe'], bounds)
      expect(mockAxiosPost).toHaveBeenCalledWith(
        'http://localhost:3100/search',
        expect.objectContaining({ categories: ['amenity/cafe'] }),
        expect.any(Object),
      )
    })

    test('computes center lat/lng from bounds midpoint', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchByCategory(['amenity/cafe'], bounds)
      expect(mockAxiosPost).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ lat: (37.78 + 37.77) / 2, lng: (-122.41 + -122.42) / 2 }),
        expect.any(Object),
      )
    })

    test('caps radius at 50km for very large bounds', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchByCategory(['amenity/cafe'], { north: 90, south: -90, east: 180, west: -180 })
      expect(mockAxiosPost).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ radius: 50000 }),
        expect.any(Object),
      )
    })

    test('passes filterTags in request body when provided', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchByCategory(['amenity/restaurant'], bounds, { filterTags: { cuisine: 'pizza' } })
      expect(mockAxiosPost).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ tags: { cuisine: 'pizza' } }),
        expect.any(Object),
      )
    })

    test('omits tags key when no filterTags provided', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchByCategory(['amenity/cafe'], bounds)
      const body = (mockAxiosPost.mock.calls[0] as any)[1]
      expect(body.tags).toBeUndefined()
    })
  })

  describe('searchAlongRoute', () => {
    const route = {
      type: 'LineString' as const,
      coordinates: [[-80.8431, 35.2271], [-81.35, 35.7248]],
    }

    test('POSTs to /search with route geometry', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchAlongRoute(route)
      expect(mockAxiosPost).toHaveBeenCalledWith(
        'http://localhost:3100/search',
        expect.objectContaining({ route }),
        expect.any(Object),
      )
    })

    test('passes query and options when provided', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchAlongRoute(route, {
        query: 'bojangles',
        buffer: 2000,
        categories: ['amenity/restaurant'],
        limit: 10,
      })
      expect(mockAxiosPost).toHaveBeenCalledWith(
        'http://localhost:3100/search',
        expect.objectContaining({
          query: 'bojangles',
          route,
          buffer: 2000,
          categories: ['amenity/restaurant'],
          limit: 10,
        }),
        expect.any(Object),
      )
    })

    test('returns adapted places', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const results = await integration.searchAlongRoute(route, { query: 'test' })
      expect(results).toHaveLength(1)
      expect(results[0].name?.value).toBe('Test Place')
    })
  })

  describe('getPlaceInfo', () => {
    test('GETs /place/{id}', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: baseResult })
      await integration.getPlaceInfo('node/123456')
      expect(mockAxiosGet).toHaveBeenCalledWith(
        'http://localhost:3100/place/node/123456',
        expect.any(Object),
      )
    })

    test('returns null on 404', async () => {
      mockAxiosGet.mockRejectedValueOnce({ response: { status: 404 } })
      expect(await integration.getPlaceInfo('node/999999')).toBeNull()
    })

    test('rethrows non-404 errors', async () => {
      mockAxiosGet.mockRejectedValueOnce({ response: { status: 500 }, message: 'Server Error' })
      await expect(integration.getPlaceInfo('node/1')).rejects.toBeDefined()
    })

    test('returns adapted place on success', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: { ...baseResult, name: 'Central Park' } })
      const place = await integration.getPlaceInfo('node/123456')
      expect(place?.name?.value).toBe('Central Park')
      expect(place?.id).toBe('osm/node/123456')
    })

    // A station opened from the transit map carries only its transitland stop
    // key — portolan writes `<feed-onestop-id>:<stop_id>` into the tile, and the
    // click falls back to it when the station has no OSM match. That used to be
    // resolved against transit.land's API, which needs a key nobody holds once
    // the transit data comes from Barrelman, so every station click 404'd.
    describe('transitland stop keys', () => {
      const station = {
        stopId: '640',
        feedId: '5',
        stopName: 'Brooklyn Bridge-City Hall',
        lat: 40.713065,
        lon: -74.004131,
        entrances: [],
        buildings: [],
        routes: [
          { routeId: '4', routeShortName: '4', routeType: 1, agencyName: 'MTA New York City Transit' },
        ],
      }

      test('resolves through the station route, not the geocoder', async () => {
        mockAxiosGet.mockResolvedValueOnce({ data: station })
        await integration.getPlaceInfo('f-dr5r-nyctsubway:640')
        expect(mockAxiosGet).toHaveBeenCalledWith(
          'http://localhost:3100/transit/station/f-dr5r-nyctsubway/640',
          expect.any(Object),
        )
      })

      test('adapts to a transit place the client opens in the transit view', async () => {
        mockAxiosGet.mockResolvedValueOnce({ data: station })
        const place = await integration.getPlaceInfo('f-dr5r-nyctsubway:640')
        expect(place?.name?.value).toBe('Brooklyn Bridge-City Hall')
        // transitStop is what routes it to the transit view rather than the
        // place detail view.
        expect(place?.transitStop?.stopId).toBe('640')
        expect(place?.transitStop?.feedOnestopId).toBe('f-dr5r-nyctsubway')
        expect(place?.geometry?.value?.center).toEqual({ lat: 40.713065, lng: -74.004131 })
        // route_type 1 is a subway, and the icon follows the mode
        expect(place?.transitStop?.mode).toBe('subway')
      })

      // Pelias gids carry a colon too; only a feed onestop id starts with 'f-'.
      test('leaves a Pelias gid on the geocoder path', async () => {
        mockAxiosGet.mockResolvedValueOnce({ data: baseResult })
        await integration.getPlaceInfo('openaddresses:address:us/ny/statewide:1234')
        expect(mockAxiosGet).toHaveBeenCalledWith(
          'http://localhost:3100/geocode/place',
          expect.objectContaining({ params: { id: 'openaddresses:address:us/ny/statewide:1234' } }),
        )
      })
    })
  })

  describe('getContainingAreas', () => {
    test('GETs /contains with lat/lng params', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getContainingAreas(37.7749, -122.4194)
      expect(mockAxiosGet).toHaveBeenCalledWith(
        'http://localhost:3100/contains',
        expect.objectContaining({ params: expect.objectContaining({ lat: 37.7749, lng: -122.4194 }) }),
      )
    })

    test('includes exclude param when provided', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getContainingAreas(37.77, -122.41, 'relation/123')
      const params = (mockAxiosGet.mock.calls[0] as any)[1].params
      expect(params.exclude).toBe('relation/123')
    })

    test('omits exclude param when not provided', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getContainingAreas(37.77, -122.41)
      const params = (mockAxiosGet.mock.calls[0] as any)[1].params
      expect(params.exclude).toBeUndefined()
    })
  })

  describe('getChildren', () => {
    test('GETs /children with id and default offset/limit', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getChildren('relation/12345')
      expect(mockAxiosGet).toHaveBeenCalledWith(
        'http://localhost:3100/children',
        expect.objectContaining({ params: expect.objectContaining({ id: 'relation/12345', limit: 20, offset: 0 }) }),
      )
    })

    test('joins categories array as comma-separated string', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getChildren('relation/1', ['amenity/cafe', 'amenity/restaurant'])
      const params = (mockAxiosGet.mock.calls[0] as any)[1].params
      expect(params.categories).toBe('amenity/cafe,amenity/restaurant')
    })

    test('includes lat/lng proximity params when both provided', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getChildren('relation/1', undefined, 10, 0, 37.77, -122.41)
      const params = (mockAxiosGet.mock.calls[0] as any)[1].params
      expect(params.lat).toBe(37.77)
      expect(params.lng).toBe(-122.41)
    })

    test('omits lat/lng when not provided', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.getChildren('relation/1')
      const params = (mockAxiosGet.mock.calls[0] as any)[1].params
      expect(params.lat).toBeUndefined()
      expect(params.lng).toBeUndefined()
    })
  })

  // ── Geocoding ─────────────────────────────────────────────────────────────

  describe('geocoding capability', () => {
    test('declares the geocoding capability so it outranks Nominatim', () => {
      expect(integration.capabilityIds).toContain('geocoding')
      expect(integration.capabilities.geocoding).toBeDefined()
    })

    test('reverseGeocode calls /geocode/reverse with the coordinate', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      await integration.reverseGeocode(37.77, -122.41)
      const [url, config] = mockAxiosGet.mock.calls[0] as any
      expect(url).toBe('http://localhost:3100/geocode/reverse')
      expect(config.params).toEqual({ lat: 37.77, lng: -122.41 })
    })

    test('reverseGeocode adapts results into the unified Place model', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [baseResult] })
      const places = await integration.reverseGeocode(37.7749, -122.4194)
      expect(places).toHaveLength(1)
      expect(places[0].name.value).toBe('Test Place')
      expect(places[0].externalIds.osm).toBe('node/123456')
    })

    test('reverseGeocode returns [] when barrelman has nothing at the point', async () => {
      mockAxiosGet.mockResolvedValueOnce({ data: [] })
      expect(await integration.reverseGeocode(0, 0)).toEqual([])
    })

    test('forward geocode goes through /search so addresses and POIs both resolve', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [baseResult] })
      const places = await integration.capabilities.geocoding.geocode(
        '9201 University City Blvd',
        37.77,
        -122.41,
      )
      const [url, body] = mockAxiosPost.mock.calls[0] as any
      expect(url).toBe('http://localhost:3100/search')
      expect(body.query).toBe('9201 University City Blvd')
      expect(body.lat).toBe(37.77)
      expect(places[0].name.value).toBe('Test Place')
    })
  })

  // ── API key authentication ────────────────────────────────────────────────

  describe('API key authentication', () => {
    test('adds Authorization: Bearer header when apiKey is configured', async () => {
      integration.initialize({ host: 'http://localhost:3100', apiKey: 'secret-key-123' })
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchPlaces('test')
      const headers = (mockAxiosPost.mock.calls[0] as any)[2].headers
      expect(headers['Authorization']).toBe('Bearer secret-key-123')
    })

    test('omits Authorization header when no apiKey', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: [] })
      await integration.searchPlaces('test')
      const headers = (mockAxiosPost.mock.calls[0] as any)[2].headers
      expect(headers['Authorization']).toBeUndefined()
    })
  })
  describe('routing host', () => {
    const route = {
      waypoints: [{ coordinate: { lat: 40.69, lng: -73.99 } }, { coordinate: { lat: 40.7, lng: -73.98 } }],
      mode: 'cycling',
    } as any
    const lanes = { coordinates: [], ways: [], maneuvers: [], profile: 'bike' } as any

    beforeEach(() => {
      integration.initialize({ host: 'http://main', apiKey: 'main-key', routingHost: 'http://routing/', routingApiKey: 'routing-key' })
    })

    test('routes and draws lanes through the routing host, with its key', async () => {
      mockAxiosPost.mockResolvedValueOnce({ data: { paths: [] } })
      mockAxiosPost.mockResolvedValueOnce({ data: { drivingSide: 'right', lanePlan: [], laneGeometry: null } })
      await integration.capabilities.routing!.getRoute(route)
      await integration.capabilities.routing!.getLanes!(lanes)
      const calls = mockAxiosPost.mock.calls as any[]
      expect(calls.map(c => c[0])).toEqual(['http://routing/route', 'http://routing/route/lanes'])
      expect(calls[0][2].headers.Authorization).toBe('Bearer routing-key')
    })

    test('falls back to the main host when the routing host fails', async () => {
      mockAxiosPost.mockRejectedValueOnce(Object.assign(new Error('bad'), { response: { status: 400 } }))
      mockAxiosPost.mockResolvedValueOnce({ data: { paths: [] } })
      await integration.capabilities.routing!.getRoute(route)
      const calls = mockAxiosPost.mock.calls as any[]
      expect(calls.map(c => c[0])).toEqual(['http://routing/route', 'http://main/route'])
      expect(calls[1][2].headers.Authorization).toBe('Bearer main-key')
    })
  })
})
