import { beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'
import { api } from '@/lib/api'
import { resolveMapEngine } from '@/lib/map/camera/map-camera'
import { loadRessel, resselOffered } from '@/lib/map/ressel/load-ressel'
import { MapEngine } from '@/types/map.types'
import { useResselAccess } from './ressel-access'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

const get = vi.mocked(api.get)
const path = '/engines/ressel/pass/build/ressel.mjs'
const refuse = (status: number) => get.mockRejectedValue({ response: { status } })

function access() {
  const canUse = useResselAccess()
  const engine = () => resolveMapEngine(MapEngine.RESSEL, true, true, canUse.value)
  return { canUse, engine }
}

const settled = () => vi.waitFor(() => expect(get).toHaveBeenCalled()).then(() => nextTick())

beforeEach(() => {
  get.mockReset().mockResolvedValue({ data: { path } })
  resselOffered.value = true
})

describe('useResselAccess', () => {
  it('offers the published engine without an account', async () => {
    const { canUse, engine } = access()
    await settled()
    expect(get).toHaveBeenCalledExactlyOnceWith('/engines/ressel', { silent: true })
    expect(canUse.value).toBe(true)
    expect(engine()).toBe(MapEngine.RESSEL)
  })

  it('shares the initial lookup between availability and engine startup', async () => {
    access()
    access()
    await settled()
    expect(get).toHaveBeenCalledTimes(1)
  })

  it.each(['https://other.example/ressel.mjs', '/engines/ressel/public/../ressel.mjs'])(
    'rejects a module outside the published namespace (%s)', async path => {
      get.mockResolvedValue({ data: { path } })
      await expect(loadRessel()).rejects.toThrow('No Ressel module')
    },
  )

  it.each([403, 404])('is not offered when the server answers %i', async status => {
    refuse(status)
    const { canUse, engine } = access()
    await vi.waitFor(() => expect(canUse.value).toBe(false))
    expect(engine()).toBe(MapEngine.MAPLIBRE)
  })

  it('stays offered through a failing server, but does not load', async () => {
    refuse(502)
    const { canUse } = access()
    await expect(loadRessel()).rejects.toThrow('No Ressel module')
    expect(canUse.value).toBe(true)
  })
})

describe('Ressel startup recovery', () => {
  it('checks the current build again and bypasses a rejected import', async () => {
    const next = '/engines/ressel/public/new/ressel.mjs'
    get.mockResolvedValueOnce({ data: { path } }).mockResolvedValueOnce({ data: { path: next } })
    const load = vi.fn().mockRejectedValueOnce(new TypeError('network')).mockResolvedValueOnce('loaded')
    expect(await loadRessel(load)).toBe('loaded')
    expect(load).toHaveBeenCalledTimes(2)
    const url = new URL(load.mock.calls[1][0])
    expect(url.origin).toBe(location.origin)
    expect(url.pathname).toBe(next)
    expect(url.searchParams.has('retry')).toBe(true)
  })

  it('stops after one retry on a persistent module failure', async () => {
    const load = vi.fn().mockRejectedValue(new Error('offline'))
    await expect(loadRessel(load)).rejects.toThrow('offline')
    expect(load).toHaveBeenCalledTimes(2)
  })

  it('does not import from a cross-origin refresh', async () => {
    get.mockResolvedValueOnce({ data: { path } }).mockResolvedValueOnce({ data: { path: 'https://other.invalid/ressel.mjs' } })
    const load = vi.fn().mockRejectedValue(new Error('failed'))
    await expect(loadRessel(load)).rejects.toThrow('failed')
    expect(load).toHaveBeenCalledTimes(1)
  })

  it('recovers from a single 502 on discovery', async () => {
    get.mockRejectedValueOnce({ response: { status: 502 } })
    const load = vi.fn().mockResolvedValue('loaded')
    await expect(loadRessel(load)).resolves.toBe('loaded')
    expect(load).toHaveBeenCalledOnce()
    expect(get).toHaveBeenCalledTimes(2)
  })
})
