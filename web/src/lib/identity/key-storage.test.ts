/**
 * Tests for the identity-seed storage, wrapped in localStorage under a
 * server-held device secret.
 */

import { describe, test, expect, beforeEach, vi } from 'vitest'

// ---------------------------------------------------------------------------
// Mock the axios `api` client used to fetch wrap secrets. Each test
// configures what the server "returns" via `apiGetImpl`.
// ---------------------------------------------------------------------------

type ApiGetImpl = (url: string) => Promise<{ data: unknown }>
let apiGetImpl: ApiGetImpl = async () => {
  throw new Error('api.get mock not configured')
}
const apiGetSpy = vi.fn((url: string) => apiGetImpl(url))

vi.mock('@/lib/api', () => ({
  api: { get: apiGetSpy },
}))

// Fixed per-test wrap secret so we can sanity-check envelope structure.
function makeSecretResponse(b64: string) {
  return { data: { secret: b64 } }
}

function randomSecretB64(): string {
  const bytes = new Uint8Array(32)
  crypto.getRandomValues(bytes)
  let s = ''
  for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i])
  return btoa(s)
}

// ---------------------------------------------------------------------------
// Common fixture seed.
// ---------------------------------------------------------------------------

function makeSeed(byte = 0x42): Uint8Array {
  const s = new Uint8Array(32)
  s.fill(byte)
  return s
}

// ---------------------------------------------------------------------------
// Fresh module import per test so the storage and wrap-key caches are clean.
// ---------------------------------------------------------------------------

async function freshKeyStorage() {
  vi.resetModules()
  return await import('./key-storage')
}

beforeEach(() => {
  window.localStorage.clear()
  apiGetImpl = async () => {
    throw new Error('api.get mock not configured')
  }
  apiGetSpy.mockClear()
})

describe('wrapped localStorage', () => {
  test('storeSeed + getSeed round-trips via device wrap secret', async () => {
    const secret = randomSecretB64()
    apiGetImpl = async () => makeSecretResponse(secret)

    const ks = await freshKeyStorage()
    const seed = makeSeed(0x11)
    await ks.storeSeed(seed)
    const out = await ks.getSeed()

    expect(out).not.toBeNull()
    expect(Array.from(out!)).toEqual(Array.from(seed))
    expect(apiGetSpy).toHaveBeenCalledWith(
      expect.stringMatching(/^users\/me\/devices\/[^/]+\/wrap-secret$/),
    )
  })

  test('stored value is a v2 envelope (first byte after base64 decode is 0x02)', async () => {
    apiGetImpl = async () => makeSecretResponse(randomSecretB64())

    const ks = await freshKeyStorage()
    await ks.storeSeed(makeSeed(0x22))

    const stored = window.localStorage.getItem('parchment-identity-seed')
    expect(stored).not.toBeNull()
    const raw = atob(stored!)
    // Envelope is substantially longer than a plain 32-byte seed; definitely
    // not the legacy shape.
    expect(raw.length).toBeGreaterThan(32)
    expect(raw.charCodeAt(0)).toBe(0x02)
  })

  test('wrap secret is fetched once per session (cached)', async () => {
    let calls = 0
    const secret = randomSecretB64()
    apiGetImpl = async () => {
      calls += 1
      return makeSecretResponse(secret)
    }

    const ks = await freshKeyStorage()
    await ks.storeSeed(makeSeed(0x33))
    await ks.getSeed()
    await ks.getSeed()

    expect(calls).toBe(1)
  })

  test('hasIdentity reflects wrapped storage', async () => {
    apiGetImpl = async () => makeSecretResponse(randomSecretB64())
    const ks = await freshKeyStorage()
    expect(await ks.hasIdentity()).toBe(false)
    await ks.storeSeed(makeSeed())
    expect(await ks.hasIdentity()).toBe(true)
    await ks.clearIdentity()
    expect(await ks.hasIdentity()).toBe(false)
  })

  test('rotation: when the server rotates the secret, getSeed returns null and clears the stale envelope', async () => {
    const originalSecret = randomSecretB64()
    apiGetImpl = async () => makeSecretResponse(originalSecret)

    const ks = await freshKeyStorage()
    await ks.storeSeed(makeSeed(0x55))
    expect(await ks.getSeed()).not.toBeNull()
    expect(
      window.localStorage.getItem('parchment-identity-seed'),
    ).not.toBeNull()

    // Simulate rotation — new module instance, server returns a different
    // secret. The cached envelope in localStorage was wrapped under the
    // old secret, so decrypt must fail, the envelope must get cleared,
    // and getSeed must return null.
    const ks2 = await freshKeyStorage()
    apiGetImpl = async () => makeSecretResponse(randomSecretB64())
    expect(await ks2.getSeed()).toBeNull()
    expect(window.localStorage.getItem('parchment-identity-seed')).toBeNull()
  })

  test('401 on wrap-secret fetch: getSeed returns null WITHOUT clearing the envelope', async () => {
    // First, write a real envelope under a valid secret.
    const secret = randomSecretB64()
    apiGetImpl = async () => makeSecretResponse(secret)

    const ks = await freshKeyStorage()
    await ks.storeSeed(makeSeed(0x77))
    const storedBefore = window.localStorage.getItem('parchment-identity-seed')
    expect(storedBefore).not.toBeNull()

    // Fresh module (wrap-key cache dropped). Server rejects auth.
    const ks2 = await freshKeyStorage()
    apiGetImpl = async () => {
      const err = new Error('Unauthorized') as Error & {
        response?: { status: number }
      }
      err.response = { status: 401 }
      throw err
    }

    expect(await ks2.getSeed()).toBeNull()
    // Envelope preserved — user signs in again, secret becomes fetchable,
    // seed recovers without a setup round-trip.
    expect(window.localStorage.getItem('parchment-identity-seed')).toBe(
      storedBefore,
    )
  })

  test('legacy plain 32-byte seed is NOT accepted — the backdoor was closed', async () => {
    // Pre-wrap deployments wrote 32 raw bytes here. Accepting that
    // shape was a soft migration ramp but also meant any 32-byte
    // blob planted by XSS would round-trip as the user's seed. We
    // closed it once wrap-secret shipped; this test guards that the
    // plain-bytes path stays dead.
    const legacy = makeSeed(0x88)
    let binary = ''
    for (let i = 0; i < legacy.length; i++)
      binary += String.fromCharCode(legacy[i])
    window.localStorage.setItem('parchment-identity-seed', btoa(binary))

    // unwrapSeed will try to fetch the wrap secret; have it succeed so
    // we observe the decryption path rather than the network-error
    // path. It should still fail to decrypt a raw 32-byte blob as a
    // v2 envelope → WrapSecretRotatedError → envelope cleared.
    apiGetImpl = async () => makeSecretResponse(randomSecretB64())

    const ks = await freshKeyStorage()
    const out = await ks.getSeed()
    expect(out).toBeNull()
    // The stored blob must have been cleared so the app falls through
    // to setup instead of looping on an unreadable value.
    expect(window.localStorage.getItem('parchment-identity-seed')).toBeNull()
  })
})
