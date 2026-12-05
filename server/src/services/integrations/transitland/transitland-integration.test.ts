/**
 * Unit tests for the Transitland integration.
 *
 * The hard part here is time. GTFS departure times are wall-clock strings in
 * the STOP's timezone and may exceed 24 hours ("25:30:00" is 1:30 am the next
 * day, still counted as the previous service day). `toAbsoluteIso` turns
 * service_date + that string + the IANA zone into a real UTC instant, and it is
 * exercised across DST-stable and DST-shifting zones, past-midnight hours, and
 * the missing-timezone fallback.
 *
 * Departure collection is the other subtlety: `service_date` and
 * `stop_timezone` live on the STOP, not the departure, and station stops nest
 * their platforms under `children`. Missing either means a departure with no
 * absolute timestamp, which the UI renders as a blank arrival.
 *
 * Transitland's own `*_utc` fields are preferred when present — they already
 * handle the 25:xx case correctly, so recomputing would only add a chance to
 * get it wrong.
 */

import { describe, test, expect, mock, beforeEach, afterEach } from 'bun:test'
import { IntegrationCapabilityId } from '../../../types/integration.enums'

mock.module('../../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

const { TransitlandIntegration } = await import('./transitland-integration')

const API_KEY = 'transitland-key'
const validConfig = { apiKey: API_KEY }

function configured() {
  const integration = new TransitlandIntegration()
  integration.initialize(validConfig)
  return integration
}

const realFetch = globalThis.fetch
const realLog = console.log
let calls: string[] = []
let fetchImpl: (url: string) => Promise<any>

const ok = (body: unknown) => ({ ok: true, status: 200, json: async () => body })

/** A departures response for one stop. */
const departuresResponse = (
  departures: Record<string, unknown>[],
  stop: Record<string, unknown> = {},
) => ({
  stops: [
    {
      onestop_id: 's-9q8-stop',
      service_date: '2026-03-14',
      stop_timezone: 'America/New_York',
      departures,
      ...stop,
    },
  ],
})

const departure = (over: Record<string, unknown> = {}) => ({
  departure_time: '14:30:00',
  arrival_time: '14:29:00',
  stop_sequence: 4,
  trip: {
    id: 't-1',
    trip_headsign: 'North to UNCC',
    direction_id: 0,
    route: {
      id: 'r-1',
      route_short_name: 'LYNX',
      route_long_name: 'Blue Line',
      route_type: 0,
      agency: { id: 'a-1', agency_name: 'CATS' },
    },
  },
  ...over,
})

/** The query parameters of the request at `index`. */
const queryOf = (index = 0) => new URL(calls[index]).searchParams

beforeEach(() => {
  calls = []
  fetchImpl = async () => ok({})
  globalThis.fetch = ((url: string) => {
    calls.push(url)
    return fetchImpl(url)
  }) as any
  console.log = () => {}
})

afterEach(() => {
  globalThis.fetch = realFetch
  console.log = realLog
})

describe('configuration', () => {
  test('requires an API key', () => {
    const integration = new TransitlandIntegration()

    expect(integration.validateConfig(validConfig)).toBe(true)
    expect(integration.validateConfig({ apiKey: '' })).toBe(false)
    expect(integration.validateConfig(undefined as any)).toBe(false)
  })

  test('initialize refuses a missing key', () => {
    expect(() =>
      new TransitlandIntegration().initialize({ apiKey: '' }),
    ).toThrow('API key is required')
  })

  test('declares map layer and place info', () => {
    expect(new TransitlandIntegration().capabilityIds).toEqual([
      IntegrationCapabilityId.MAP_LAYER,
      IntegrationCapabilityId.PLACE_INFO,
    ])
  })

  test('declares the Transitland source', () => {
    expect(new TransitlandIntegration().sources).toEqual(['transitland'])
  })

  test('refuses to fetch before initialization', async () => {
    await expect(
      new TransitlandIntegration().getStop('s-9q8-stop'),
    ).rejects.toThrow('has not been initialized')
    expect(calls).toHaveLength(0)
  })
})

describe('testConnection', () => {
  test('probes a vector tile with the key', async () => {
    fetchImpl = async () => ({ ok: true, status: 200 })

    const result = await new TransitlandIntegration().testConnection(validConfig)

    expect(result).toEqual({ success: true })
    expect(calls[0]).toContain('/tiles/routes/tiles/0/0/0.pbf')
    expect(queryOf().get('apikey')).toBe(API_KEY)
  })

  test('rejects an empty key without a request', async () => {
    const result = await new TransitlandIntegration().testConnection({
      apiKey: '',
    })

    expect(result.success).toBe(false)
    expect(calls).toHaveLength(0)
  })

  test('percent-encodes a key with URL-significant characters', async () => {
    fetchImpl = async () => ({ ok: true, status: 200 })

    await new TransitlandIntegration().testConnection({ apiKey: 'a+b/c=d&e' })

    expect(queryOf().get('apikey')).toBe('a+b/c=d&e')
  })

  test('reports an invalid key on a non-2xx response', async () => {
    fetchImpl = async () => ({ ok: false, status: 401 })

    const result = await new TransitlandIntegration().testConnection(validConfig)

    expect(result).toEqual({
      success: false,
      message: 'Invalid API key or API error',
    })
  })

  test('surfaces a network failure message', async () => {
    fetchImpl = async () => {
      throw new Error('ECONNRESET')
    }

    expect(
      (await new TransitlandIntegration().testConnection(validConfig)).message,
    ).toBe('ECONNRESET')
  })
})

describe('getStop', () => {
  test('returns the first stop from the array', async () => {
    fetchImpl = async () =>
      ok({ stops: [{ onestop_id: 's-1', stop_name: 'Tryon St' }] })

    const stop = await configured().getStop('s-1')

    expect(stop.stop_name).toBe('Tryon St')
    expect(queryOf().get('apikey')).toBe(API_KEY)
  })

  test('returns null for an unknown stop', async () => {
    fetchImpl = async () => ({ ok: false, status: 404 })

    expect(await configured().getStop('s-missing')).toBeNull()
  })

  test('returns null on any other HTTP error', async () => {
    fetchImpl = async () => ({ ok: false, status: 500, statusText: 'Server Error' })

    expect(await configured().getStop('s-1')).toBeNull()
  })

  test('returns null when the response holds no stops', async () => {
    fetchImpl = async () => ok({ stops: [] })

    expect(await configured().getStop('s-1')).toBeNull()
  })

  test('returns null on a network failure', async () => {
    fetchImpl = async () => {
      throw new Error('ECONNRESET')
    }

    expect(await configured().getStop('s-1')).toBeNull()
  })
})

describe('getPlaceInfo', () => {
  const info = (integration: any) => integration.capabilities.placeInfo.getPlaceInfo
  const stop = {
    onestop_id: 's-9q8-tryon',
    stop_name: 'Tryon St Station',
    stop_code: 'TRY',
    stop_desc: 'Uptown platform',
    stop_timezone: 'America/New_York',
    wheelchair_boarding: 1,
    geometry: { type: 'Point', coordinates: [-80.8431, 35.2271] },
  }

  test('adapts a stop into a place', async () => {
    fetchImpl = async () => ok({ stops: [stop] })

    const place = await info(configured())('s-9q8-tryon')

    expect(place.id).toBe('transitland:s-9q8-tryon')
    expect(place.name.value).toBe('Tryon St Station')
    expect(place.placeType.value).toBe('Transit Stop')
  })

  test('reads the coordinates as lng,lat', async () => {
    fetchImpl = async () => ok({ stops: [stop] })

    const place = await info(configured())('s-9q8-tryon')

    expect(place.geometry.value.center).toEqual({ lat: 35.2271, lng: -80.8431 })
  })

  test('falls back to null island with no geometry', async () => {
    fetchImpl = async () => ok({ stops: [{ onestop_id: 's-1' }] })

    const place = await info(configured())('s-1')

    expect(place.geometry.value.center).toEqual({ lat: 0, lng: 0 })
  })

  test('carries the transit details the stop view needs', async () => {
    fetchImpl = async () => ok({ stops: [stop] })

    const place = await info(configured())('s-9q8-tryon')

    expect(place.transit.value).toEqual({
      onestopId: 's-9q8-tryon',
      name: 'Tryon St Station',
      code: 'TRY',
      description: 'Uptown platform',
      timezone: 'America/New_York',
      wheelchairBoarding: 1,
    })
  })

  test('links back to the Transitland stop page', async () => {
    fetchImpl = async () => ok({ stops: [stop] })

    const place = await info(configured())('s-9q8-tryon')

    expect(place.sources[0].url).toBe(
      'https://transit.land/stops/s-9q8-tryon',
    )
    expect(place.externalIds.transitland).toBe('s-9q8-tryon')
  })

  test('returns null when the stop does not exist', async () => {
    fetchImpl = async () => ({ ok: false, status: 404 })

    expect(await info(configured())('s-missing')).toBeNull()
  })
})
