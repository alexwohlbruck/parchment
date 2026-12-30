import { afterEach, describe, expect, spyOn, test } from 'bun:test'
import { Type, type TSchema } from '../../server/node_modules/@sinclair/typebox/build/esm/index.mjs'
import { Value } from '../../server/node_modules/@sinclair/typebox/build/esm/value/index.mjs'
import { permissions } from '../../server/src/constants/permissions'
import { sessionAccessSchema, sessionUserSchema } from '../../server/src/controllers/auth/auth.schemas'
import { identitySchema } from '../../server/src/controllers/user/user.schemas'
import { categorySearchResponseSchema } from '../../server/src/controllers/search/search.schemas'
import { personalBlobSchema, wrapSecretSchema } from '../../server/src/controllers/identity/identity.schemas'
import { deviceListSchema } from '../../server/src/controllers/devices/devices.schemas'
import { blockSchema, reportPageSchema } from '../../server/src/controllers/moderation/moderation.schemas'
import {
  bookmarkSchema,
  bookmarkWithCollectionsSchema,
  canvasSchema,
  collectionForUserSchema,
  collectionWithBookmarksSchema,
  sharedCollectionSchema,
  defaultLayerGroupTemplateSchema,
  defaultLayerTemplateSchema,
  routeSchema,
  savedTripSchema,
} from '../../server/src/controllers/library/library.schemas'
import { decryptEnvelopeString } from '../../web/src/lib/identity/crypto-envelope'
import { derivePersonalKey, deriveAllKeys, PERSONAL_KEY_CONTEXT, importPublicKey } from '../../web/src/lib/identity/key-derivation'
import { buildRelationshipId, decryptLocationFromFriendV2 } from '../../web/src/lib/identity/friend-encryption'
import { decryptDeviceInfo } from '../../web/src/lib/identity/device-encryption'
import { decryptCollectionMetadata, decryptCollectionPoint, decryptTripBody, decryptTripMetadata } from '../../web/src/lib/identity/library-crypto'
import { buildPlaceIndex, searchPlaceIndex } from '../../web/src/lib/offline/search/place-index'
import { decodeStreetGraph, nearestNode } from '../../web/src/lib/offline/streets/street-graph'
import { shortestPath } from '../../web/src/lib/offline/streets/street-router'
import { decodeTimetable, departuresFrom } from '../../web/src/lib/offline/transit/timetable'
import { planJourneys } from '../../web/src/lib/offline/transit/raptor'
import { HANDLE, USER } from './account'
import { fixtureSeed } from './identity'
import { DISCOVERY_PLACE } from './fixtures/locations'
import { handle } from './server'
import { MAXSPEED_SHIFT, STREET_EDGE_STRIDE, STREET_FLAGS } from '../../server/src/types/offline-package.types'

const ORIGIN = 'http://localhost:8790'
const call = (path: string, init?: RequestInit) =>
  handle(new Request(ORIGIN + path, { ...init, headers: { authorization: 'Bearer anything', 'content-type': 'application/json', ...init?.headers } }), { offline: true })
const json = async (path: string, init?: RequestInit) => {
  const res = await call(path, init)
  expect(res.status).toBe(200)
  return res.json()
}
const post = (path: string, body: unknown) => json(path, { method: 'POST', body: JSON.stringify(body) })

function expectShape(schema: TSchema, value: unknown) {
  const errors = [...Value.Errors(schema, value)].slice(0, 3).map((e) => `${e.path}: ${e.message}`)
  expect(errors).toEqual([])
}

describe('account', () => {
  test('holds every server permission, the top plan and the admin role', async () => {
    const access = await json('/auth/sessions/current/permissions')
    expectShape(sessionAccessSchema, access)
    expect(access.permissions.sort()).toEqual(permissions.map((p) => p.id as string).sort())
    expect(access.subscription).toMatchObject({ tier: 'premium', isPremium: true })
    expect(access.roles).toContain('admin')
  })

  test('accepts any bearer token and echoes it, with a named user and an avatar it serves', async () => {
    const session = await json('/auth/sessions/current')
    expectShape(sessionUserSchema, session.user)
    expect(session.token).toBe('anything')
    expect(session.user.firstName).toBeTruthy()
    expect(session.user.alias).toBeTruthy()
    const avatar = await call(new URL(session.user.picture).pathname)
    expect(avatar.headers.get('content-type')).toContain('image/jpeg')
  })

  test("identity keys are the fixture seed's", async () => {
    const identity = await json('/users/me/identity')
    expectShape(identitySchema, identity)
    expect(importPublicKey(identity.signingKey)).toEqual(deriveAllKeys(fixtureSeed).signing.publicKey)
  })

  test('each device keeps its own wrap secret, so restoring identity can seal the seed', async () => {
    const secret = await json('/users/me/devices/device-a1b2c3d4/wrap-secret')
    expectShape(wrapSecretSchema, secret)
    expect(await json('/users/me/devices/device-a1b2c3d4/wrap-secret')).toEqual(secret)
    expect(await json('/users/me/devices/device-e5f6a7b8/wrap-secret')).not.toEqual(secret)
  })

  test('sessions include a watch', async () => {
    const list = await json('/auth/sessions')
    expect(list.some((s: { platform: string | null }) => s.platform === 'watchos')).toBe(true)
  })
})

describe('account deletion and moderation', () => {
  test('deleting the account needs the step-up code', async () => {
    expect(await post('/users/me/delete/step-up', {})).toEqual({ method: 'email' })
    const del = (body: unknown) => call('/users/me', { method: 'DELETE', body: JSON.stringify(body) })
    expect((await del({ confirm: 'delete-my-account' })).status).toBe(403)
    expect((await del({ confirm: 'delete-my-account', code: '12345678' })).status).toBe(204)
  })

  test('reports and blocks match the server schemas', async () => {
    expectShape(reportPageSchema, await json('/moderation/reports?status=open'))
    const { block } = await post('/moderation/blocks', { authorKey: 'mangrove:Sam', label: 'Sam' })
    expectShape(blockSchema, block)
    const { blocks } = await json('/moderation/blocks')
    expect(blocks.map((b: { label: string }) => b.label)).toContain('Sam')
    expect((await call(`/moderation/blocks/${block.id}`, { method: 'DELETE' })).status).toBe(204)
  })
})

describe('library', () => {
  test('lists match the server schemas', async () => {
    expectShape(Type.Array(collectionForUserSchema), await json('/library/collections'))
    expectShape(Type.Array(bookmarkWithCollectionsSchema), await json('/library/bookmarks'))
    expectShape(Type.Array(bookmarkSchema), await json('/library/bookmarks/frequents'))
    expectShape(Type.Array(routeSchema), await json('/library/routes'))
    expectShape(Type.Array(savedTripSchema), await json('/library/trips'))
    expectShape(Type.Array(canvasSchema), await json('/library/canvases'))
    const defaults = await json('/library/layers/defaults')
    expectShape(Type.Array(defaultLayerTemplateSchema), defaults.layers)
    expectShape(Type.Array(defaultLayerGroupTemplateSchema), defaults.groups)
  })

  test('each collection opens with its places', async () => {
    for (const { id, scheme } of await json('/library/collections')) {
      const collection = await json(`/library/collections/${id}`)
      expectShape(collectionWithBookmarksSchema, collection)
      const places = scheme === 'user-e2ee' ? (await json(`/library/collections/${id}/encrypted-points`)).points : collection.bookmarks
      expect(places.length).toBeGreaterThan(0)
    }
  })

  test('a private collection opens under the fixture seed', async () => {
    const [row] = (await json('/library/collections')).filter((c: { scheme: string }) => c.scheme === 'user-e2ee')
    const source = { seed: fixtureSeed }
    expect(decryptCollectionMetadata({ envelope: row.metadataEncrypted, source, userId: row.userId, collectionId: row.id }).name).toBe('Date night')
    const { points } = await json(`/library/collections/${row.id}/encrypted-points`)
    const names = points.map((point: { id: string; encryptedData: string }) =>
      decryptCollectionPoint({ point, source, ownerUserId: row.userId, collectionId: row.id }).name)
    expect(names).toEqual(['Haberdish', 'Snug Harbor', 'Romare Bearden Park'])
  })

  test('a friend shares a collection, which opens with their places', async () => {
    const shared = await json('/library/collections/shared-with-me')
    expectShape(Type.Array(sharedCollectionSchema), shared)
    expect(shared.map((c: { name: string }) => c.name)).toEqual(['Lunch near uptown'])
    const collection = await json(`/library/collections/${shared[0].id}`)
    expectShape(collectionWithBookmarksSchema, collection)
    expect(collection.role).toBe('viewer')
    expect(collection.bookmarks.length).toBe(3)
  })

  test('home and work are frequents', async () => {
    const types = (await json('/library/bookmarks/frequents')).map((b: { frequentType: string }) => b.frequentType)
    expect(types).toEqual(expect.arrayContaining(['home', 'work']))
  })

  test('saved routes and trips cover every mode each one takes', async () => {
    const routes = await json('/library/routes')
    expect(routes.map((r: { mode: string }) => r.mode).sort()).toEqual(['cycling', 'driving', 'walking'])
    const trips = await json('/library/trips')
    const modes = trips.map((t: { bodyEncrypted: string; id: string }) => decryptTripBody<{ request: { mode: string } }>({ seed: fixtureSeed, userId: USER.id, tripId: t.id, envelope: t.bodyEncrypted }).request.mode)
    expect(modes.sort()).toEqual(['cycling', 'driving', 'transit', 'walking'])
  })

  test('saved trips open with the fixture seed', async () => {
    const [trip] = await json('/library/trips')
    expect(decryptTripMetadata({ envelope: trip.metadataEncrypted, seed: fixtureSeed, userId: USER.id, tripId: trip.id }).name).toBeTruthy()
  })

  test('recents are personal blobs sealed to the fixture seed', async () => {
    const blob = await json('/users/me/blobs/recent-places')
    expectShape(personalBlobSchema, blob)
    const opened = JSON.parse(
      decryptEnvelopeString({
        envelope: blob.encryptedBlob,
        key: derivePersonalKey(fixtureSeed),
        aad: { userId: USER.id, recordType: 'personal-blob', recordId: 'recent-places', keyContext: PERSONAL_KEY_CONTEXT },
      }),
    )
    expect(opened.entries.length).toBeGreaterThan(0)
  })
})

describe('lookout', () => {
  test('sharing with a friend and seeing them only on request stick until changed', async () => {
    const handles = async () => (await json('/location/e2ee/config')).configs.map((c: { friendHandle: string }) => c.friendHandle)
    const [friend] = await handles()
    expect((await json(`/location/e2ee/config/${encodeURIComponent(friend)}`, { method: 'DELETE' })).deleted).toBe(true)
    expect(await handles()).not.toContain(friend)
    await post('/location/e2ee/config', { friendHandle: friend, enabled: true, expiresAt: null })
    expect(await handles()).toContain(friend)

    expect((await json('/location/e2ee/settings')).notifyOnLook).toBe(true)
    await json('/location/e2ee/settings', { method: 'PUT', body: JSON.stringify({ notifyOnLook: false }) })
    expect((await json('/location/e2ee/settings')).notifyOnLook).toBe(false)
    await json('/location/e2ee/settings', { method: 'PUT', body: JSON.stringify({ notifyOnLook: true }) })
  })

  test("friends' locations open with this account's key", async () => {
    const { friends } = await json('/friends')
    const { locations } = await json('/location/e2ee/friends')
    expect(locations.length).toBeGreaterThan(0)
    for (const row of locations) {
      const friend = friends.find((f: { friendHandle: string }) => f.friendHandle === row.senderHandle)
      const location = decryptLocationFromFriendV2({
        blob: row.encryptedLocation,
        myEncryptionPrivateKey: deriveAllKeys(fixtureSeed).encryption.privateKey,
        senderSigningPublicKey: importPublicKey(friend.friendSigningKey),
        binding: { senderId: row.senderHandle, recipientId: HANDLE, relationshipId: buildRelationshipId(row.senderHandle, HANDLE), timestamp: row.nonce },
      })
      expect(Math.abs(location.lat - 35.23)).toBeLessThan(0.1)
    }
  })

  test('devices match the schema and their names open', async () => {
    const list = await json('/devices')
    expectShape(deviceListSchema, list)
    const [device] = list.devices
    expect(decryptDeviceInfo({ seed: fixtureSeed, userId: USER.id, deviceId: device.id, envelope: device.encryptedInfo }).name).toBeTruthy()
  })
})

describe('places and trips', () => {
  test('place details are recorded, with hours and photos', async () => {
    const place = await json(`/places/details?source=osm&id=${DISCOVERY_PLACE}`)
    expect(place.openingHours).toBeTruthy()
    expect(place.photos.length).toBeGreaterThan(0)
  })

  test('a recorded place opens by name too, and fields=watch answers the subset', async () => {
    const cafe = await json(`/places/details?name=${encodeURIComponent('Amelie’s French Bakery and Cafe')}&lat=35.25&lng=-80.8&fields=watch`)
    expect(cafe.id).toBe('osm/node/13002620838')
    expect(cafe.openingHours.value.regularHours.length).toBeGreaterThan(0)
    expect(cafe.contactInfo.phone.value).toBeTruthy()
    expect(cafe.photos).toEqual([])
    expect(cafe.tags).toBeUndefined()
    expect(JSON.stringify(cafe).length).toBeLessThan(20_000)
  })

  test('"Located in" leaves out time zones', async () => {
    const res = await json(`/places/widgets/related_places?strategy=parent&osmId=${DISCOVERY_PLACE}`)
    const names = res.data.value.parents.map((p: { name: string }) => p.name)
    expect(names.length).toBeGreaterThan(0)
    expect(names.some((n: string) => /time ?zone/i.test(n))).toBe(false)
  })

  test('category search answers with recorded places of that kind, nearest first, without a write or an upstream request', async () => {
    const fetchSpy = spyOn(globalThis, 'fetch')
    const bounds = { north: 35.26, south: 35.22, east: -80.80, west: -80.85 }
    const coffee = await post('/search/category', { presetId: 'group/coffee_shop', bounds })
    expectShape(categorySearchResponseSchema, coffee)
    expect(coffee.results.length).toBeGreaterThan(3)
    expect(coffee.results.every((p: { icon: { presetId: string } }) => p.icon.presetId.startsWith('amenity/cafe'))).toBe(true)
    expect(await post('/search/category', { presetId: 'group/coffee_shop', bounds })).toMatchObject({ results: coffee.results })
    const page = await post('/search/category', { presetId: 'amenity/cafe', bounds, maxResults: 2 })
    expect(page).toMatchObject({ hasMore: true, results: [{}, {}] })
    expect(fetchSpy).not.toHaveBeenCalled()
    fetchSpy.mockRestore()
  })

  test('category search asks production, read-only, for a preset with no recorded places', async () => {
    const fuel = { presetId: 'amenity/fuel', results: [{ id: 'node/1' }], hasMore: false }
    const fetchSpy = spyOn(globalThis, 'fetch').mockResolvedValue(Response.json(fuel))
    const body = { presetId: 'amenity/fuel', bounds: { north: 35.25, south: 35.2, east: -80.8, west: -80.87 }, maxResults: 5 }
    expect(await post('/search/category', body)).toEqual(fuel)
    const [url, init] = fetchSpy.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('https://api.parchment.app/search/category')
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body as string)).toEqual(body)
    expect(new Headers(init.headers).get('authorization')).toBeNull()
    fetchSpy.mockRestore()
  })

  test('trip plans leave in the future, and transit rides a line', async () => {
    const plan = await post('/directions', { selectedMode: 'transit' })
    for (const { trip } of plan.trips) expect(Date.parse(trip.earliestStartTime)).toBeGreaterThan(Date.now())
    const ride = plan.trips[0].trip.segments.find((s: { mode: string }) => s.mode === 'transit')
    expect(ride.details.transitDetails.route.shortName).toBeTruthy()
  })

  test("a planned ride's stops answer departures, the booked run live", async () => {
    const plan = await post('/directions', { selectedMode: 'transit' })
    const ride = plan.trips[0].trip.segments.find((s: { mode: string }) => s.mode === 'transit').details.transitDetails
    const stop = ride.departureStop
    const boards = await json(`/transit/departures?lat=${stop.location.lat}&lng=${stop.location.lng}&radius=50`)
    const booked = boards[0].departures.find((d: { tripId: string }) => d.tripId === ride.trip.id)
    expect(booked).toMatchObject({ realTime: true, scheduledDepartureTime: new Date(stop.departureTime).toISOString() })
    expect(Date.parse(booked.departureTime) - Date.parse(stop.departureTime)).toBe(120_000)
  })

  test('a reroute heads straight back to the segment end', async () => {
    const answer = await post('/directions/reroute', { position: { lat: 35.25, lng: -80.81 }, destination: { lat: 35.2516, lng: -80.8079 }, mode: 'walking' })
    expect(answer.segment).toMatchObject({ mode: 'walking', instructions: [{ type: 'start' }, { type: 'destination' }] })
    expect(answer.segment.distance).toBeGreaterThan(200)
    expect(answer.segment.geometry.at(-1)).toEqual({ lat: 35.2516, lng: -80.8079 })
  })
})

describe('timeline and ask', () => {
  test('a day has places and a transit ride on a line', async () => {
    const day = await json('/location-history?start=2026-12-10T05:00:00Z&end=2026-12-11T05:00:00Z&timezone=America/New_York')
    const stops = day.entries.filter((e: { type: string }) => e.type === 'stop')
    const ride = day.entries.find((e: { mode?: string }) => e.mode === 'transit')
    expect(stops.length).toBeGreaterThan(3)
    expect(ride.transitLegs[0].line.name).toBeTruthy()
  })

  test('Sunday rides the subway uptown', async () => {
    const day = await json('/location-history?start=2026-12-06T05:00:00Z&end=2026-12-07T05:00:00Z&timezone=America/New_York')
    const ride = day.entries.find((e: { mode?: string }) => e.mode === 'transit')
    expect(ride.transitLegs[0].line).toMatchObject({ name: 'Blue', routeType: 'subway' })
    expect(day.entries.filter((e: { type: string }) => e.type === 'stop').map((e: { name: string }) => e.name)).toContain('Discovery Place Science')
    expect(await json('/location-history?start=2026-12-06T05:00:00Z&end=2026-12-07T05:00:00Z&timezone=America/New_York')).toEqual(day)
  })

  test('Saturday flies home from LaGuardia after a night on Rogers Avenue', async () => {
    const day = await json('/location-history?start=2026-12-05T05:00:00Z&end=2026-12-06T05:00:00Z&timezone=America/New_York')
    const flight = day.entries.find((e: { mode?: string }) => e.mode === 'flight')
    expect(flight.flight.from.code).toBe('LGA')
    expect(flight.geometry.length).toBeGreaterThan(10)
    expect(day.entries.filter((e: { type: string }) => e.type === 'stop').map((e: { name: string }) => e.name)).toEqual(['139 Rogers Avenue', 'Home'])
  })

  test('Dawarich credentials are sealed for the app to open', async () => {
    const dawarich = (await json('/integrations/configured')).find((i: { integrationId: string }) => i.integrationId === 'dawarich')
    expect(dawarich.scheme).toBe('user-e2ee')
    expect(dawarich.encryptedConfig).toBeTruthy()
  })

  test('Ask streams an answer and finishes', async () => {
    expect((await json('/ask/access')).allowed).toBe(true)
    const text = await (await call('/ask', { method: 'POST', body: JSON.stringify({ question: 'coffee?' }) })).text()
    expect(text).toContain('event: answer')
    expect(text.trim().endsWith('data: {"type":"done"}')).toBe(true)
  })
})

describe('offline packages', () => {
  afterEach(() => (globalThis.fetch as unknown as { mockRestore?: () => void }).mockRestore?.())
  const BBOX = '-80.86,35.21,-80.79,35.26'
  const pkg = async (kind: string, query = '') => {
    const res = await handle(new Request(`${ORIGIN}/offline/${kind}?bbox=${BBOX}${query}`, { headers: { authorization: 'Bearer anything' } }), {})
    expect(res.status).toBe(200)
    return res.json()
  }

  test('all three are served locally, never from production', async () => {
    const fetchSpy = spyOn(globalThis, 'fetch')
    for (const kind of ['places', 'timetable', 'streets']) expect((await pkg(kind)).bounds).toEqual(BBOX.split(',').map(Number))
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  test('places search finds a recorded place and a station', async () => {
    const index = buildPlaceIndex((await pkg('places')).places)
    expect(searchPlaceIndex(index, 'discovery')[0].place.id).toBe(DISCOVERY_PLACE)
    expect(searchPlaceIndex(index, '7th street')[0].place.transit?.stopId).toBe('7th')
  })

  test('the street graph routes from NoDa to uptown', async () => {
    const graph = decodeStreetGraph(await pkg('streets'))
    const from = nearestNode(graph, -80.8079, 35.2517, 'walking')!
    const to = nearestNode(graph, -80.841, 35.2296, 'walking')!
    expect(shortestPath(graph, from, to, 'walking')!.distance).toBeGreaterThan(4000)
  })

  test('the timetable runs for the days asked, with trips from now', async () => {
    const pack = await pkg('timetable', '&days=3')
    expect(pack.days).toBe(3)
    const tt = decodeTimetable(pack)
    const now = Math.floor(Date.now() / 1000)
    expect(departuresFrom(tt, 0, now, 3).length).toBe(3)
    const [journey] = planJourneys(tt, { access: new Map([[0, 60]]), egress: new Map([[3, 60]]), departAfter: now })
    expect(journey.rides).toBe(1)
    expect(journey.arrive - journey.depart).toBeLessThan(40 * 60)
  })

  test('a malformed box is refused', async () => {
    expect((await call('/offline/places?bbox=charlotte')).status).toBe(422)
    expect((await call(`/offline/timetable?bbox=${BBOX}&days=30`)).status).toBe(422)
  })

  test('the driving corridor has a one-way, a way back to the route and a banned left', async () => {
    const fetchSpy = spyOn(globalThis, 'fetch')
    const geometry = [{ lat: 35.2474, lng: -80.8107 }, { lat: 35.2393, lng: -80.8198 }]
    const pack = await json('/offline/corridor', { method: 'POST', body: JSON.stringify({ geometry }) })
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(pack.profile).toBe('driving')
    const edges = Array.from({ length: pack.edges.length / STREET_EDGE_STRIDE }, (_, e) => {
      const [from, to, , flags, name] = pack.edges.slice(e * STREET_EDGE_STRIDE, (e + 1) * STREET_EDGE_STRIDE)
      return { from, to, flags, name: pack.names[name] as string }
    })
    const named = (name: string) => edges.find(e => e.name === name)!
    expect(edges.every(e => e.flags & STREET_FLAGS.CAR)).toBe(true)
    expect(named('East 35th Street').flags & STREET_FLAGS.CAR_FORWARD_ONLY).toBeTruthy()
    expect(named('Yadkin Avenue').flags & (STREET_FLAGS.CAR_FORWARD_ONLY | STREET_FLAGS.CAR_BACKWARD_ONLY)).toBe(0)
    expect(named('North Davidson Street').flags >> MAXSPEED_SHIFT).toBe(56)
    const [from, to, kind] = pack.restrictions
    expect(edges[from].name).toBe('North Davidson Street')
    expect(edges[to].name).toBe('East 34th Street')
    expect(edges[to].from).toBe(edges[from].to)
    expect(kind).toBe(0)
  })

  test('a corridor with one point or a radius out of range is refused', async () => {
    const one = [{ lat: 35.2474, lng: -80.8107 }]
    expect((await call('/offline/corridor', { method: 'POST', body: JSON.stringify({ geometry: one }) })).status).toBe(422)
    const two = [...one, { lat: 35.2393, lng: -80.8198 }]
    expect((await call('/offline/corridor', { method: 'POST', body: JSON.stringify({ geometry: two, radius: 50 }) })).status).toBe(422)
  })
})

describe('writes and upstream', () => {
  afterEach(() => (globalThis.fetch as unknown as { mockRestore?: () => void }).mockRestore?.())

  test('writes succeed locally with no upstream request', async () => {
    const fetchSpy = spyOn(globalThis, 'fetch')
    const created = await post('/library/collections', { name: 'New' })
    expect(created).toMatchObject({ success: true, name: 'New' })
    expect((await call('/library/collections/x', { method: 'DELETE' })).status).toBe(204)
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  test('unknown private reads are not proxied', async () => {
    const res = await handle(new Request(`${ORIGIN}/users/me/secret`), {})
    expect(res.status).toBe(404)
  })
})

describe('watch tiles', () => {
  test('the 31i manifest and a tile', async () => {
    const manifest = await json('/tiles/raster/manifest')
    const path = manifest.template.replace('{version}', manifest.version).replace('{variant}', 'watch-dark').replace('{scale}', '2').replace('{z}', '3').replace('{x}', '2').replace('{y}', '3')
    const tile = new Uint8Array(await (await call(path)).arrayBuffer())
    expect([...tile.slice(1, 4)].map((c) => String.fromCharCode(c)).join('')).toBe('PNG')
  })
})

describe('outdoors (31n)', () => {
  const tilePath = (manifest: any, variant: string, z: number, x: number, y: number) =>
    manifest.template.replace('{version}', manifest.version).replace('{variant}', variant).replace('{scale}', '1').replace('{z}', `${z}`).replace('{x}', `${x}`).replace('{y}', `${y}`)

  test('the manifest lists the outdoors variants with backgrounds, and each draws its own tile', async () => {
    const manifest = await json('/tiles/raster/manifest')
    for (const v of ['outdoors-light', 'outdoors-dark', 'outdoors-light-ft', 'outdoors-dark-ft']) {
      expect(manifest.variants).toContain(v)
      expect(manifest.background[v]).toMatch(/^#/)
    }
    const bytes = async (variant: string) => new Uint8Array(await (await call(tilePath(manifest, variant, 15, 9125, 12965))).arrayBuffer())
    const [standard, metres, feet] = await Promise.all([bytes('watch-light'), bytes('outdoors-light'), bytes('outdoors-light-ft')])
    expect(metres).not.toEqual(standard)
    expect(feet).not.toEqual(metres)
    expect((await call(tilePath(manifest, 'outdoors-sepia', 15, 9125, 12965))).status).toBe(404)
  })

  test('directions add an elevation profile beside each trip only when asked', async () => {
    const plain = await post('/directions', { selectedMode: 'walking' })
    expect(plain.trips[0].elevationProfile).toBeUndefined()
    const plan = await post('/directions', { selectedMode: 'walking', elevation: true })
    const profile = plan.trips[0].elevationProfile
    expect(profile.distances.length).toBe(profile.elevations.length)
    expect(profile.distances.length).toBeLessThanOrEqual(200)
    expect(profile.ascent).toBeGreaterThanOrEqual(0)
  })

  test('the Trails category gives routes their length and climb, in the server\'s shape', async () => {
    const trails = await post('/search/category', { presetId: 'group/trails', bounds: { north: 35.3, south: 35.2, east: -80.7, west: -80.9 } })
    expectShape(categorySearchResponseSchema, trails)
    const [trailhead, cross, reedy] = trails.results
    expect(trailhead.trail).toBeUndefined()
    expect(cross.trail).toEqual({ value: { length: 12800, ascent: 140 } })
    expect(reedy.trail).toEqual({ value: { length: 6500, ascent: null } })
  })
})

describe('watch packs', () => {
  test('a saved area renders, then downloads as a PMTiles archive that resumes with Range', async () => {
    const created = await call('/tiles/raster/packs', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ bounds: { west: -80.85, south: 35.22, east: -80.84, north: 35.23 }, variant: 'watch-dark', minZoom: 13, maxZoom: 14 }),
    })
    expect(created.status).toBe(202)
    const { packId, tileCount } = await created.json()
    expect(tileCount).toBeGreaterThan(0)
    expect((await json(`/tiles/raster/packs/${packId}`)).status).toBe('rendering')
    const realNow = Date.now
    Date.now = () => realNow() + 10_000
    try {
      const ready = await json(`/tiles/raster/packs/${packId}`)
      expect(ready.status).toBe('ready')
      const whole = new Uint8Array(await (await call(`/tiles/raster/packs/${packId}/file`)).arrayBuffer())
      expect(whole.length).toBe(ready.bytes)
      expect(new TextDecoder().decode(whole.slice(0, 7))).toBe('PMTiles')
      const rest = await call(`/tiles/raster/packs/${packId}/file`, { headers: { Range: 'bytes=100-' } })
      expect(rest.status).toBe(206)
      expect(new Uint8Array(await rest.arrayBuffer())).toEqual(whole.slice(100))
    } finally {
      Date.now = realNow
    }
  })

  test('refuses an area too big to save', async () => {
    const res = await call('/tiles/raster/packs', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ bounds: { west: -82, south: 34, east: -79, north: 36.5 }, variant: 'watch-dark', maxZoom: 18 }),
    })
    expect(res.status).toBe(413)
  })
})

describe('photorealistic 3D tiles', () => {
  const tiles = '/proxy/google/3dtiles/'
  const control = (body: unknown) => post('/__test/photorealistic', body)
  afterEach(() => control({ status: 200, permission: true }))

  test("serve the fixture in Google's shape: absolute child paths, the session only on the root's links", async () => {
    const root = await json(`${tiles}root.json?key=proxy`)
    const uris = root.root.children.map((child: any) => child.content.uri)
    expect(uris).toContain('/v1/3dtiles/datasets/charlotte/files/q2.json?session=fixture-session')
    const external = await json(`${tiles}datasets/charlotte/files/q2.json?session=fixture-session`)
    expect(external.root.content.uri).toBe('/v1/3dtiles/datasets/charlotte/files/q2.glb')
    const glb = await call(`${tiles}datasets/charlotte/files/q2.glb?session=fixture-session`)
    expect(glb.headers.get('content-type')).toBe('model/gltf-binary')
  })

  test('refuse a child without the session, or a request without a bearer', async () => {
    expect((await call(`${tiles}datasets/charlotte/files/q0.glb`)).status).toBe(400)
    const unsigned = await handle(new Request(`${ORIGIN}${tiles}root.json`), { offline: true })
    expect(unsigned.status).toBe(401)
  })

  test('revalidate with the ETag', async () => {
    const first = await call(`${tiles}root.json`)
    const etag = first.headers.get('etag')!
    expect(first.headers.get('cache-control')).toContain('max-age')
    expect((await call(`${tiles}root.json`, { headers: { 'if-none-match': etag } })).status).toBe(304)
  })

  test('answer a forced status, and 403 once the permission is revoked', async () => {
    await control({ status: 429 })
    expect((await call(`${tiles}root.json`)).status).toBe(429)
    await control({ status: 200, permission: false })
    expect((await call(`${tiles}root.json`)).status).toBe(403)
    const access = await json('/auth/sessions/current/permissions')
    expect(access.permissions).not.toContain('premium:photorealistic_3d')
  })
})
