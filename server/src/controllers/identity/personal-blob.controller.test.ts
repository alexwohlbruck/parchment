/**
 * Endpoint tests for the personal-blob controller.
 *
 * The blob payload is opaque to the server, so the contract worth pinning down
 * is the envelope: permission gating, the blob-type character whitelist, the
 * 204-on-empty-slot behaviour, and the defaults applied to optional fields.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import {
  authMockModule,
  setAuthUser,
  setHasPermission,
  setPermissions,
  resetAuth,
  TEST_USER,
} from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'
import { PermissionId } from '../../types/auth.types'

const blobRow = {
  encryptedBlob: 'ciphertext',
  nonce: 'nonce-1',
  kmVersion: 3,
  updatedAt: '2026-01-01T00:00:00.000Z',
}

const getPersonalBlob = mock(
  async (_userId: string, _type: string) => blobRow as typeof blobRow | null,
)
const putPersonalBlob = mock(
  async (_userId: string, _type: string, _payload: unknown) => undefined,
)
const deletePersonalBlob = mock(async (_userId: string, _type: string) => undefined)
const listPersonalBlobTypes = mock(async (_userId: string) => [
  { blobType: 'settings', kmVersion: 3 },
])
// Not called by this controller, but integration.service (imported for a
// constant) needs it to resolve against the mocked module.
const getPersonalBlobsByTypePrefix = mock(async (_userId: string, _prefix: string) => [])

class StaleKmVersion extends Error {
  constructor(readonly current: number) {
    super('stale')
  }
}
mock.module('../../services/user/personal-blob.service', () => ({
  getPersonalBlob,
  putPersonalBlob,
  StaleKmVersion,
  deletePersonalBlob,
  listPersonalBlobTypes,
  getPersonalBlobsByTypePrefix,
}))

mock.module('../../middleware/auth.middleware', () => authMockModule())

const personalBlob = (await import('./personal-blob.controller')).default
const app = createTestApp(personalBlob)

beforeEach(() => {
  resetAuth()
  getPersonalBlob.mockClear()
  putPersonalBlob.mockClear()
  deletePersonalBlob.mockClear()
  listPersonalBlobTypes.mockClear()
})

describe('permission gating', () => {
  const routes = [
    ['get', '/users/me/blobs'],
    ['get', '/users/me/blobs/settings'],
    ['put', '/users/me/blobs/settings'],
    ['delete', '/users/me/blobs/settings'],
  ] as const

  for (const [method, path] of routes) {
    test(`${method.toUpperCase()} ${path} rejects an unauthenticated caller`, async () => {
      setAuthUser(null)

      const res = await req(app)[method](path, { body: { encryptedBlob: 'x' } })

      expect(res.status).toBe(401)
    })

    test(`${method.toUpperCase()} ${path} rejects a caller without the library permission`, async () => {
      setHasPermission(false)

      const res = await req(app)[method](path, { body: { encryptedBlob: 'x' } })

      expect(res.status).toBe(403)
    })
  }

  describe('a read-only caller', () => {
    beforeEach(() => setPermissions([PermissionId.LIBRARY_READ]))

    for (const [method, path] of routes.filter(([m]) => m === 'get')) {
      test(`can ${method.toUpperCase()} ${path}`, async () => {
        const res = await req(app)[method](path)

        expect(res.status).not.toBe(403)
      })
    }

    for (const [method, path] of routes.filter(([m]) => m !== 'get')) {
      test(`cannot ${method.toUpperCase()} ${path}`, async () => {
        const res = await req(app)[method](path, { body: { encryptedBlob: 'x' } })

        expect(res.status).toBe(403)
      })
    }
  })
})

describe('GET /users/me/blobs', () => {
  test('lists the caller’s blob types with their key-material versions', async () => {
    const res = await req(app).get('/users/me/blobs')

    expect(res.status).toBe(200)
    expect(listPersonalBlobTypes).toHaveBeenCalledWith(TEST_USER.id)
    expect(res.body).toEqual({ blobs: [{ blobType: 'settings', kmVersion: 3 }] })
  })

  test('still answers at the deprecated /me/blobs', async () => {
    const res = await req(app).get('/me/blobs')

    expect(res.status).toBe(200)
    expect(res.body).toEqual({ blobs: [{ blobType: 'settings', kmVersion: 3 }] })
  })
})

describe('GET /users/me/blobs/:type', () => {
  test('returns the stored blob', async () => {
    const res = await req(app).get('/users/me/blobs/settings')

    expect(res.status).toBe(200)
    expect(getPersonalBlob).toHaveBeenCalledWith(TEST_USER.id, 'settings')
    expect(res.body).toEqual(blobRow)
  })

  test('returns 204, not 404, for a slot that was never written', async () => {
    getPersonalBlob.mockResolvedValueOnce(null)

    const res = await req(app).get('/users/me/blobs/settings')

    // An empty slot is a normal state for a fresh client, not a missing
    // resource — clients treat 404 as an error.
    expect(res.status).toBe(204)
  })

  test('rejects a blob type with characters outside the whitelist', async () => {
    const res = await req(app).get('/users/me/blobs/bad type!')

    expect(res.status).toBe(400)
    expect(res.body.message).toBe('Invalid blob type')
    expect(getPersonalBlob).not.toHaveBeenCalled()
  })

  test('rejects a blob type longer than 64 characters', async () => {
    const res = await req(app).get(`/users/me/blobs/${'a'.repeat(65)}`)

    expect(res.status).toBe(400)
    expect(getPersonalBlob).not.toHaveBeenCalled()
  })

  test('accepts dots, colons, dashes and underscores in a type', async () => {
    const res = await req(app).get('/users/me/blobs/app.settings:v2-beta_1')

    expect(res.status).toBe(200)
    expect(getPersonalBlob).toHaveBeenCalledWith(TEST_USER.id, 'app.settings:v2-beta_1')
  })
})

describe('PUT /users/me/blobs/:type', () => {
  test('stores the blob for the caller', async () => {
    const res = await req(app).put('/users/me/blobs/settings', {
      body: { encryptedBlob: 'ciphertext', nonce: 'n1', kmVersion: 5 },
    })

    expect(res.status).toBe(204)
    expect(res.body).toBe('')
    expect(putPersonalBlob).toHaveBeenCalledWith(TEST_USER.id, 'settings', {
      encryptedBlob: 'ciphertext',
      nonce: 'n1',
      kmVersion: 5,
    })
  })

  test('defaults nonce to empty and kmVersion to 1 when omitted', async () => {
    await req(app).put('/users/me/blobs/settings', { body: { encryptedBlob: 'ciphertext' } })

    expect(putPersonalBlob).toHaveBeenCalledWith(TEST_USER.id, 'settings', {
      encryptedBlob: 'ciphertext',
      nonce: '',
      kmVersion: 1,
    })
  })

  test('409s with the current version when the blob is sealed under an old key', async () => {
    putPersonalBlob.mockImplementationOnce(async () => {
      throw new StaleKmVersion(6)
    })

    const res = await req(app).put('/users/me/blobs/settings', {
      body: { encryptedBlob: 'ciphertext', kmVersion: 5 },
    })

    expect(res.status).toBe(409)
    expect(res.body.kmVersion).toBe(6)
  })

  test('rejects a body with no encryptedBlob', async () => {
    const res = await req(app).put('/users/me/blobs/settings', { body: { nonce: 'n1' } })

    expect(res.status).toBe(422)
    expect(putPersonalBlob).not.toHaveBeenCalled()
  })

  test('rejects an invalid blob type before writing', async () => {
    const res = await req(app).put('/users/me/blobs/bad type!', {
      body: { encryptedBlob: 'ciphertext' },
    })

    expect(res.status).toBe(400)
    expect(putPersonalBlob).not.toHaveBeenCalled()
  })
})

describe('DELETE /users/me/blobs/:type', () => {
  test('deletes the blob', async () => {
    const res = await req(app).delete('/users/me/blobs/settings')

    expect(res.status).toBe(204)
    expect(res.body).toBe('')
    expect(deletePersonalBlob).toHaveBeenCalledWith(TEST_USER.id, 'settings')
  })

  test('rejects an invalid blob type before deleting', async () => {
    const res = await req(app).delete('/users/me/blobs/bad type!')

    expect(res.status).toBe(400)
    expect(deletePersonalBlob).not.toHaveBeenCalled()
  })
})
