/**
 * Endpoint tests for the directions controller.
 *
 * Two distinct surfaces: trip planning (schema validation plus the
 * departure-before-arrival rule) and the persisted trip snapshots — which are deliberately unauthenticated, using an unguessable
 * capability token as the access control, with a size cap and a 30-day TTL.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { createDbMock } from '../../test/db-mock'
import { createTestApp, req } from '../../test/app'

const planTrip = mock(async (_request: any) => ({
  trips: [{ id: 'trip-1', mode: 'multi' }],
}))

mock.module('../../services/directions/trip.service', () => ({
  tripService: { planTrip },
}))

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

mock.module('../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

const directions = (await import('./directions.controller')).default
const app = createTestApp(directions)

const waypoints = [
  { location: { lat: 35.2, lng: -80.8 }, type: 'origin' },
  { location: { lat: 35.3, lng: -80.9 }, type: 'destination' },
]

beforeEach(() => {
  dbMock.reset()
  planTrip.mockClear()
  planTrip.mockImplementation(async () => ({ trips: [{ id: 'trip-1', mode: 'multi' }] }))
})

describe('POST /directions', () => {
  test('plans a trip from two waypoints', async () => {
    const res = await req(app).post('/directions', { body: { waypoints } })

    expect(res.status).toBe(200)
    expect(res.body.trips).toHaveLength(1)
    expect(planTrip.mock.calls[0][0].waypoints).toHaveLength(2)
  })

  test('422s with fewer than two waypoints', async () => {
    const res = await req(app).post('/directions', {
      body: { waypoints: [waypoints[0]] },
    })

    expect(res.status).toBe(422)
    expect(planTrip).not.toHaveBeenCalled()
  })

  test('422s on an unknown waypoint type', async () => {
    const res = await req(app).post('/directions', {
      body: {
        waypoints: [{ location: { lat: 1, lng: 2 }, type: 'layover' }, waypoints[1]],
      },
    })

    expect(res.status).toBe(422)
  })

  test('422s on an unknown travel mode', async () => {
    const res = await req(app).post('/directions', {
      body: { waypoints, selectedMode: 'teleport' },
    })

    expect(res.status).toBe(422)
  })

  test('422s on an unknown sort preference', async () => {
    const res = await req(app).post('/directions', {
      body: { waypoints, sortPreference: 'prettiest' },
    })

    expect(res.status).toBe(422)
  })

  test('422s on a routing preference outside its 0–1 range', async () => {
    const res = await req(app).post('/directions', {
      body: { waypoints, routingPreferences: { safetyVsSpeed: 5 } },
    })

    expect(res.status).toBe(422)
  })

  test('422s on an unsupported vehicle type', async () => {
    const res = await req(app).post('/directions', {
      body: { waypoints, availableVehicles: [{ id: 'v1', type: 'hovercraft' }] },
    })

    expect(res.status).toBe(422)
  })

  test('generates a requestId and timestamp when the client omits them', async () => {
    await req(app).post('/directions', { body: { waypoints } })

    const request = planTrip.mock.calls[0][0]
    expect(request.requestId).toMatch(/^trip-/)
    expect(new Date(request.timestamp).toISOString()).toBe(request.timestamp)
  })

  test('honours a client-supplied requestId', async () => {
    await req(app).post('/directions', {
      body: { waypoints, requestId: 'client-req-1' },
    })

    expect(planTrip.mock.calls[0][0].requestId).toBe('client-req-1')
  })

  test('resolves the language from the request', async () => {
    await req(app).post('/directions', {
      body: { waypoints },
      headers: { 'accept-language': 'es-ES' },
    })

    expect(planTrip.mock.calls[0][0].language).toBe('es-ES')
  })

  test('passes vehicles and access points through', async () => {
    await req(app).post('/directions', {
      body: {
        waypoints,
        availableVehicles: [
          { id: 'v1', type: 'car', energyType: 'electric', location: { lat: 1, lng: 2 } },
        ],
        knownAccessPoints: [{ osmId: 'node/1', code: 'A' }],
      },
    })

    const request = planTrip.mock.calls[0][0]
    expect(request.availableVehicles[0]).toMatchObject({
      id: 'v1',
      type: 'car',
      energyType: 'electric',
    })
    expect(request.knownAccessPoints).toHaveLength(1)
  })

  test('errors when departure is not before arrival', async () => {
    const res = await req(app).post('/directions', {
      body: {
        waypoints,
        preferredDepartureTime: '2026-01-02T10:00:00Z',
        preferredArrivalTime: '2026-01-02T09:00:00Z',
      },
    })

    expect(res.status).toBeGreaterThanOrEqual(400)
    expect(planTrip).not.toHaveBeenCalled()
  })

  test('adds an elevation profile beside each trip only when asked', async () => {
    const geometry = [
      { lat: 35.2, lng: -80.8, elevation: 200 },
      { lat: 35.201, lng: -80.8, elevation: 230 },
      { lat: 35.202, lng: -80.8, elevation: 215 },
    ]
    planTrip.mockImplementation(async () => ({
      trips: [{ trip: { segments: [{ mode: 'walking', geometry, totalElevationGain: 30, totalElevationLoss: 15 }] }, rank: 1 }],
    }) as any)

    const plain = await req(app).post('/directions', { body: { waypoints } })
    expect(plain.body.trips[0].elevationProfile).toBeUndefined()

    const res = await req(app).post('/directions', { body: { waypoints, elevation: true } })
    expect(res.status).toBe(200)
    const profile = res.body.trips[0].elevationProfile
    expect(profile.elevations).toEqual([200, 230, 215])
    expect(profile.distances[0]).toBe(0)
    expect(profile).toMatchObject({ ascent: 30, descent: 15 })
    expect(res.body.trips[0].trip.segments).toHaveLength(1)
  })

  test('422s on a non-boolean elevation flag', async () => {
    const res = await req(app).post('/directions', { body: { waypoints, elevation: 'yes' } })
    expect(res.status).toBe(422)
  })

  test('surfaces a planning failure rather than returning an empty 200', async () => {
    planTrip.mockRejectedValueOnce(new Error('no route found'))

    const res = await req(app).post('/directions', { body: { waypoints } })

    expect(res.status).toBeGreaterThanOrEqual(400)
  })
})

describe('POST /directions/snapshots — snapshot persistence', () => {
  const segment = {
    mode: 'walking',
    duration: 600,
    distance: 800,
    legIndex: 0,
    startTime: '2026-12-04T12:00:00.000Z',
    endTime: '2026-12-04T12:10:00.000Z',
    geometry: [{ lat: 35.2, lng: -80.8 }, { lat: 35.3, lng: -80.9 }],
    instructions: [{ text: 'Head north' }],
    lineName: 'Blue',
  }
  const trip = {
    id: 'trip-1',
    mode: 'walking',
    vehicleType: 'walking',
    summary: { totalDuration: 600, totalDistance: 800, hasTolls: false },
    segments: [segment],
    startTime: '2026-12-04T12:00:00.000Z',
    endTime: '2026-12-04T12:10:00.000Z',
    isRecommended: true,
    rank: 1,
    provider: 'multimodal',
  }
  const snapshot = {
    request: { wp: ['35.2,-80.8', '35.3,-80.9'], mode: 'walking', sig: 'abc' },
    trip,
  }
  let ip = 0
  const post = (body: unknown) =>
    req(app).post('/directions/snapshots', { body, headers: { 'x-forwarded-for': `10.0.0.${++ip}` } })

  test('stores a snapshot and returns its token', async () => {
    const res = await post(snapshot)

    expect(res.status).toBe(200)
    expect(res.body.id).toMatch(/^[0-9a-f]{16}$/)
    expect(dbMock.inserted[0]).toMatchObject({ request: snapshot.request, userId: null })
  })

  test('keeps segment fields the schema does not name', async () => {
    await post(snapshot)

    expect((dbMock.inserted[0] as any).trip.segments[0].lineName).toBe('Blue')
  })

  test('still answers at the deprecated /directions/trips', async () => {
    const res = await req(app).post('/directions/trips', { body: snapshot, headers: { 'x-forwarded-for': '10.8.8.8' } })

    expect(res.status).toBe(200)
    expect(res.body.id).toMatch(/^[0-9a-f]{16}$/)
  })

  test('the token is random, not derived from the payload', async () => {
    const first = await post(snapshot)
    const second = await post(snapshot)

    // The unguessable token IS the access control for these rows.
    expect(first.body.id).not.toBe(second.body.id)
  })

  test('sets a 30-day expiry', async () => {
    const res = await post(snapshot)

    const ttl = new Date(res.body.expiresAt).getTime() - Date.now()
    expect(ttl).toBeGreaterThan(29 * 24 * 3600 * 1000)
    expect(ttl).toBeLessThanOrEqual(30 * 24 * 3600 * 1000)
  })

  test('413s on an oversized snapshot', async () => {
    const huge = { ...snapshot, trip: { ...trip, summary: { ...trip.summary, blob: 'x'.repeat(400_000) } } }

    const res = await post(huge)

    expect(res.status).toBe(413)
    expect(dbMock.insertCount).toBe(0)
  })

  test('rejects a payload that is not a trip', async () => {
    for (const body of [{ request: {} }, { request: {}, trip: { blob: 'x' } }, { ...snapshot, trip: { ...trip, segments: [] } }]) {
      expect((await post(body)).status).toBe(422)
    }
    expect(dbMock.insertCount).toBe(0)
  })

  test('rejects request params that are not strings', async () => {
    const res = await post({ ...snapshot, request: { wp: { nested: true } } })

    expect(res.status).toBe(422)
  })

  test('is unauthenticated by design', async () => {
    const res = await post(snapshot)

    expect(res.status).toBe(200)
  })

  test('limits signed-out callers to 10 an hour per IP, across both paths', async () => {
    const from = (path = '/directions/snapshots') => req(app).post(path, { body: snapshot, headers: { 'x-forwarded-for': '10.9.9.9' } })
    for (let i = 0; i < 10; i++) expect((await from(i % 2 ? '/directions/trips' : undefined)).status).toBe(200)

    expect((await from()).status).toBe(429)
  })
})

describe('GET /directions/snapshots/:id', () => {
  const storedRow = () => ({
    id: 'abc123',
    request: { waypoints },
    trip: { id: 'trip-1' },
    createdAt: new Date('2026-01-01T00:00:00Z'),
    expiresAt: new Date(Date.now() + 3600_000),
  })

  test('returns the stored snapshot', async () => {
    dbMock.queueSelect([storedRow()])

    const res = await req(app).get('/directions/snapshots/abc123')

    expect(res.status).toBe(200)
    expect(res.body.id).toBe('abc123')
    expect(res.body.trip).toEqual({ id: 'trip-1' })
    expect(res.body.createdAt).toBe('2026-01-01T00:00:00.000Z')
  })

  test('404s for an unknown token', async () => {
    dbMock.queueSelect([])

    const res = await req(app).get('/directions/snapshots/nope')

    expect(res.status).toBe(404)
    expect(res.body.message).toBe('Trip snapshot not found')
  })

  test('404s and deletes an expired snapshot', async () => {
    dbMock.queueSelect([
      { ...storedRow(), expiresAt: new Date(Date.now() - 1000) },
    ])

    const res = await req(app).get('/directions/snapshots/abc123')

    expect(res.status).toBe(404)
    expect(res.body.message).toBe('Trip snapshot expired')
    expect(dbMock.deleteCount).toBe(1)
  })

  test('is unauthenticated so a shared trip link works cross-device', async () => {
    dbMock.queueSelect([storedRow()])

    const res = await req(app).get('/directions/snapshots/abc123')

    expect(res.status).toBe(200)
  })
})
