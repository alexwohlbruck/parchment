import { describe, test, expect, mock, beforeEach } from 'bun:test'
import {
  authMockModule,
  setAuthUser,
  setHasPermission,
  setPermissions,
  resetAuth,
  TEST_USER,
} from '../../test/auth-mock'
import { PermissionId } from '../../types/auth.types'
import { createTestApp, req } from '../../test/app'

const tripRow = { id: 'trip-1', userId: TEST_USER.id }

const getSavedTrips = mock(async (_userId: string) => [tripRow])
const createSavedTrip = mock(async (userId: string) => ({ ...tripRow, userId }))
const getSavedTripById = mock(
  async (_id: string, _userId: string) => tripRow as typeof tripRow | undefined,
)
const updateSavedTrip = mock(
  async (_id: string, _userId: string, patch: any) =>
    ({ ...tripRow, ...patch }) as typeof tripRow | undefined,
)
const deleteSavedTrip = mock(async (_id: string, _userId: string) => true)
const setSavedTripArchived = mock(async () => tripRow)

mock.module('../../services/library/saved-trips.service', () => ({
  getSavedTrips,
  createSavedTrip,
  getSavedTripById,
  updateSavedTrip,
  deleteSavedTrip,
  setSavedTripArchived,
}))

mock.module('../../middleware/auth.middleware.js', () => authMockModule())
mock.module('../../middleware/auth.middleware', () => authMockModule())

const trips = (await import('./saved-trips.controller')).default
const app = createTestApp(trips)

beforeEach(() => {
  resetAuth()
  for (const fn of [getSavedTrips, createSavedTrip, getSavedTripById, updateSavedTrip, deleteSavedTrip]) {
    fn.mockClear()
  }
})

describe('gating', () => {
  const endpoints = [
    ['get', '/trips'],
    ['post', '/trips'],
    ['get', '/trips/trip-1'],
    ['put', '/trips/trip-1'],
    ['delete', '/trips/trip-1'],
  ] as const

  for (const [method, path] of endpoints) {
    test(`${method.toUpperCase()} ${path} rejects an unauthenticated caller`, async () => {
      setAuthUser(null)
      expect((await req(app)[method](path, { body: {} })).status).toBe(401)
    })

    test(`${method.toUpperCase()} ${path} rejects a caller without the library permission`, async () => {
      setHasPermission(false)
      expect((await req(app)[method](path, { body: {} })).status).toBe(403)
    })
  }

  describe('a read-only caller', () => {
    beforeEach(() => setPermissions([PermissionId.LIBRARY_READ]))

    for (const [method, path] of endpoints) {
      test(`${method === 'get' ? 'can' : 'cannot'} ${method.toUpperCase()} ${path}`, async () => {
        const res = await req(app)[method](path, { body: {} })

        if (method === 'get') expect(res.status).not.toBe(403)
        else expect(res.status).toBe(403)
      })
    }
  })
})

test('creates the trip for the session user, whatever the body says', async () => {
  const res = await req(app).post('/trips', { body: { userId: 'someone-else' } as any })

  expect(res.status).toBe(200)
  expect(createSavedTrip).toHaveBeenCalledWith(TEST_USER.id)
})

test('stores only the encrypted envelopes', async () => {
  const res = await req(app).put('/trips/trip-1', {
    body: { metadataEncrypted: 'meta', bodyEncrypted: 'body', userId: 'x' } as any,
  })

  expect(res.status).toBe(200)
  expect(updateSavedTrip).toHaveBeenCalledWith('trip-1', TEST_USER.id, {
    metadataEncrypted: 'meta',
    bodyEncrypted: 'body',
  })
})

test('404s on a trip the caller does not own', async () => {
  getSavedTripById.mockResolvedValueOnce(undefined)
  updateSavedTrip.mockResolvedValueOnce(undefined)
  deleteSavedTrip.mockResolvedValueOnce(false)

  expect((await req(app).get('/trips/other')).status).toBe(404)
  expect((await req(app).put('/trips/other', { body: { bodyEncrypted: 'x' } })).status).toBe(404)
  expect((await req(app).delete('/trips/other')).status).toBe(404)
})
