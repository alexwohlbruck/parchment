import { beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '@/lib/api'
import { RESSEL_CACHE } from '@/lib/map/ressel/kept-module'
import { askForRessel, keptBuild } from '@/lib/map/ressel/load-ressel'
import { OFFLINE_CACHE } from '@/lib/offline/offline-cache-key'
import { forgetRessel, keepRessel, resselModuleBytes } from './ressel-module.service'
import { savedForRessel } from './saved-tile.service'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

const ROOT = 'https://api.test/proxy/barrelman'
const files = [{ name: 'fonts/a.ttf', bytes: 20 }, { name: 'ressel.mjs', bytes: 10 }]
const get = vi.mocked(api.get)
const serve = (build: string, pass = 'pass') => get.mockResolvedValue({ data: { path: `/engines/ressel/${pass}/${build}/ressel.mjs`, files } })

/** Cache Storage, as far as the app uses it. */
function fakeCaches() {
  const stores = new Map<string, Map<string, Response>>()
  const cacheOf = (name: string) => {
    if (!stores.has(name)) stores.set(name, new Map())
    const held = stores.get(name)!
    return {
      match: async (url: string) => held.get(url)?.clone(),
      put: async (url: string, response: Response) => void held.set(url, response),
      keys: async () => [...held.keys()].map(url => ({ url })),
      delete: async (request: { url: string }) => held.delete(request.url),
    }
  }
  return {
    stores,
    open: async (name: string) => cacheOf(name),
    delete: async (name: string) => stores.delete(name),
    match: async (url: string, { cacheName }: { cacheName: string }) => stores.get(cacheName)?.get(url)?.clone(),
  }
}

let storage: ReturnType<typeof fakeCaches>
let pack = 'objects.1.pack'
const fetched = vi.fn(async (url: string) => new Response(url.endsWith('/objects/models') ? JSON.stringify({ file: pack }) : `body of ${url}`))
const kept = () => [...(storage.stores.get(RESSEL_CACHE)?.keys() ?? [])].map(url => url.replace(/^https?:\/\/[^/]+/, '')).sort()

beforeEach(() => {
  localStorage.clear()
  storage = fakeCaches()
  pack = 'objects.1.pack'
  vi.stubGlobal('caches', storage)
  vi.stubGlobal('fetch', fetched)
  fetched.mockClear()
  get.mockReset()
})

describe('the Ressel engine on the device', () => {
  it('is kept whole, without the pass in its address', async () => {
    serve('one')
    expect(await resselModuleBytes()).toBeGreaterThan(30)
    await keepRessel(ROOT)
    expect(kept()).toEqual([
      '/engines/ressel/kept/one/fonts/a.ttf', '/engines/ressel/kept/one/ressel.mjs',
      '/proxy/barrelman/objects/models', '/proxy/barrelman/objects/models/objects.1.pack',
    ])
    expect(keptBuild()).toBe('one')
    expect(await resselModuleBytes()).toBe(0)
  })

  it('starts from the kept build without a network, and only then', async () => {
    serve('one')
    await keepRessel(ROOT)
    get.mockRejectedValue(new Error('Network Error'))
    expect((await askForRessel())?.path).toBe('/engines/ressel/kept/one/ressel.mjs')
    get.mockRejectedValue({ response: { status: 502 } })
    expect(await askForRessel()).toBeUndefined()
  })

  it('is replaced by the build in use, and fetched once per build', async () => {
    serve('one')
    await keepRessel(ROOT)
    serve('one', 'another-pass')
    fetched.mockClear()
    await keepRessel(ROOT)
    expect(fetched.mock.calls.map(([url]) => url).filter(url => url.includes('/engines/') || url.endsWith('.pack'))).toEqual([])
    serve('two')
    pack = 'objects.2.pack'
    await keepRessel(ROOT)
    expect(kept().join()).not.toMatch(/one|objects\.1/)
    expect(keptBuild()).toBe('two')
  })

  it('stays the build it was while a new one does not arrive whole', async () => {
    serve('one')
    await keepRessel(ROOT)
    serve('two')
    fetched.mockImplementationOnce(async () => new Response(null, { status: 500 }))
    await expect(keepRessel(ROOT)).rejects.toThrow()
    expect(keptBuild()).toBe('one')
    expect(kept()).toContain('/engines/ressel/kept/one/ressel.mjs')
  })

  it('goes at sign-out, also when a download is still under way', async () => {
    serve('one')
    const keeping = keepRessel(ROOT)
    await forgetRessel()
    await keeping
    expect(keptBuild()).toBeNull()
    expect(kept()).toEqual([])
  })

  it('is not fetched any further once it goes, and leaves nothing when that fetch fails', async () => {
    serve('one')
    fetched.mockImplementationOnce(async url => {
      await forgetRessel()
      return new Response(`body of ${url}`)
    })
    await keepRessel(ROOT)
    expect(fetched).toHaveBeenCalledOnce()
    expect(kept()).toEqual([])

    fetched.mockImplementationOnce(async url => new Response(url)).mockImplementationOnce(async () => {
      await forgetRessel()
      throw new TypeError('Failed to fetch')
    })
    await expect(keepRessel(ROOT)).rejects.toThrow()
    expect(kept()).toEqual([])
    expect(keptBuild()).toBeNull()
  })
})

describe('tiles saved for the engine', () => {
  it('come from the detail tile, with only the layers asked for', async () => {
    const layer = [0x1a, 7, 0x0a, 5, ...new TextEncoder().encode('woods')]
    const other = [0x1a, 7, 0x0a, 5, ...new TextEncoder().encode('roads')]
    const cache = await storage.open(OFFLINE_CACHE)
    await cache.put(`${ROOT}/detail/14/1/2?v=1&elevation=7&fixtures=1&campus=1&decks=1`, new Response(Uint8Array.from([...other, ...layer])))
    const saved = await savedForRessel(ROOT, `${ROOT}/woods,object_areas/14/1/2`)
    expect([...new Uint8Array(await saved!.arrayBuffer())]).toEqual(layer)
    expect(await savedForRessel(ROOT, `${ROOT}/woods,object_areas/14/9/9`)).toBeUndefined()
  })

  it('come in one piece from several saved tiles, or with what there is of them', async () => {
    const layer = (name: string) => [0x1a, name.length + 2, 0x0a, name.length, ...new TextEncoder().encode(name)]
    const cache = await storage.open(OFFLINE_CACHE)
    const bytes = async () => [...new Uint8Array(await (await savedForRessel(ROOT, `${ROOT}/woods,stairs/14/3/4`))!.arrayBuffer())]
    await cache.put(`${ROOT}/detail/14/3/4?v=1&elevation=7&fixtures=1&campus=1&decks=1`, new Response(Uint8Array.from([...layer('roads'), ...layer('woods')])))
    expect(await bytes()).toEqual(layer('woods'))
    await cache.put(`${ROOT}/stairs/14/3/4`, new Response(Uint8Array.from(layer('stairs'))))
    expect(await bytes()).toEqual([...layer('stairs'), ...layer('woods')])
  })
})
