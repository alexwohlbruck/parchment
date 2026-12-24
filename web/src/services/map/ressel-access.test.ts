import { beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { api } from '@/lib/api'
import { resolveMapEngine } from '@/lib/map/camera/map-camera'
import { loadRessel, resselOffered } from '@/lib/map/ressel/load-ressel'
import { PermissionId } from '@/types/auth.types'
import { MapEngine } from '@/types/map.types'
import { useResselAccess } from './ressel-access'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

const get = vi.mocked(api.get)
const path = '/engines/ressel/pass/build/ressel.mjs'
const refuse = (status: number) => get.mockRejectedValue({ response: { status } })

function access(granted: PermissionId[]) {
  const permissions = ref(granted)
  const canUse = effectScope().run(() => useResselAccess(id => permissions.value.includes(id)))!
  const engine = () => resolveMapEngine(MapEngine.RESSEL, true, true, canUse.value)
  return { permissions, canUse, engine }
}

const settled = () => vi.waitFor(() => expect(get).toHaveBeenCalled()).then(() => nextTick())

beforeEach(() => {
  get.mockReset().mockResolvedValue({ data: { path } })
  resselOffered.value = true
})

describe('useResselAccess', () => {
  it('offers the engine to an account with its permission', async () => {
    const { canUse, engine } = access([PermissionId.MAP_RESSEL_ENGINE])
    await settled()
    expect(get).toHaveBeenCalledExactlyOnceWith('/engines/ressel', { silent: true })
    expect(canUse.value).toBe(true)
    expect(engine()).toBe(MapEngine.RESSEL)
  })

  it.each([
    ['a signed-out person', []],
    ['an account with every other permission', Object.values(PermissionId).filter(id => id !== PermissionId.MAP_RESSEL_ENGINE)],
  ])('gives %s MapLibre, even with Ressel saved, and asks for nothing', async (_who, granted) => {
    const { canUse, engine } = access(granted)
    await nextTick()
    expect(canUse.value).toBe(false)
    expect(engine()).toBe(MapEngine.MAPLIBRE)
    expect(get).not.toHaveBeenCalled()
  })

  it('goes back to MapLibre when the permission is taken away', async () => {
    const { permissions, engine } = access([PermissionId.MAP_RESSEL_ENGINE])
    await settled()
    permissions.value = []
    expect(engine()).toBe(MapEngine.MAPLIBRE)
  })

  it.each([403, 404])('is not offered when the server answers %i', async status => {
    refuse(status)
    const { canUse, engine } = access([PermissionId.MAP_RESSEL_ENGINE])
    await vi.waitFor(() => expect(canUse.value).toBe(false))
    expect(engine()).toBe(MapEngine.MAPLIBRE)
  })

  it('stays offered through a failing server, but does not load', async () => {
    refuse(502)
    const { canUse } = access([PermissionId.MAP_RESSEL_ENGINE])
    await expect(loadRessel()).rejects.toThrow('No Ressel module')
    expect(canUse.value).toBe(true)
  })
})
