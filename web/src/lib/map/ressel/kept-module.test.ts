import { afterEach, describe, expect, it, vi } from 'vitest'
import { keptKey, serveModuleFile } from './kept-module'

const file = 'https://map.test/engines/ressel/public/r32/ressel.mjs'

afterEach(() => vi.unstubAllGlobals())

describe('saved Ressel modules', () => {
  it('loads a saved build without sending its device-only address to the server', async () => {
    const saved = new Response('module')
    const match = vi.fn().mockResolvedValue(saved)
    vi.stubGlobal('caches', { match })
    vi.stubGlobal('fetch', vi.fn())
    const key = keptKey(file)
    expect(await serveModuleFile(new Request(key + '?retry=1'))).toBe(saved)
    expect(match).toHaveBeenCalledWith(key, { cacheName: 'ressel-module' })
    expect(fetch).not.toHaveBeenCalled()
  })

  it('does not substitute a saved file when the server denies a public file', async () => {
    const denied = new Response(null, { status: 403 })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(denied))
    vi.stubGlobal('caches', { match: vi.fn() })
    expect(await serveModuleFile(new Request(file))).toBe(denied)
    expect(caches.match).not.toHaveBeenCalled()
  })

  it('uses only the same saved build if a public request loses its connection', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('network')))
    const saved = new Response('saved')
    vi.stubGlobal('caches', { match: vi.fn().mockResolvedValue(saved) })
    expect(await serveModuleFile(new Request(file))).toBe(saved)
    expect(caches.match).toHaveBeenCalledWith(keptKey(file), { cacheName: 'ressel-module' })
  })
})
