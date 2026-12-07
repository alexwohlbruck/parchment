import 'fake-indexeddb/auto'
import { describe, test, expect, beforeEach, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { deleteVaultKeys } from '@/services/storage/local-vault.service'
import { clearAllUserCaches } from '@/services/auth/user-cache.service'
import { useRoutesStore } from '@/stores/library/routes.store'
import { useCanvasesStore } from '@/stores/library/canvases.store'
import { useSyncStore } from '@/stores/sync.store'
import { reportServerUnreachable } from '@/lib/connectivity'
import type { Route } from '@/types/routes.types'

const SECRET = 'Secret garden'

function seedPlaintext() {
  localStorage.setItem('routes', JSON.stringify([{ id: 'r1', name: SECRET, body: { name: SECRET } }]))
  localStorage.setItem('canvases', JSON.stringify([{ id: 'c1', name: SECRET, body: { layers: [] } }]))
  localStorage.setItem(
    'parchment-sync-queue',
    JSON.stringify([
      { id: 'q1', type: 'x', payload: { name: SECRET }, label: `Save "${SECRET}"`, createdAt: 0, attempts: 0, status: 'pending' },
    ]),
  )
}

function storageHolds(text: string): string[] {
  return Object.keys(localStorage).filter(key => localStorage.getItem(key)?.includes(text))
}

beforeEach(async () => {
  localStorage.clear()
  await deleteVaultKeys()
  localStorage.setItem('parchment-user', JSON.stringify({ id: 'u1' }))
  reportServerUnreachable()
  setActivePinia(createPinia())
})

describe('sealed account state', () => {
  test('plaintext from before sealing loads, then is sealed in place', async () => {
    seedPlaintext()
    const routes = useRoutesStore()
    const canvases = useCanvasesStore()
    const sync = useSyncStore()

    await vi.waitFor(() => {
      expect(routes.routes.map(r => r.name)).toEqual([SECRET])
      expect(canvases.canvases.map(c => c.name)).toEqual([SECRET])
      expect(sync.queue.map(q => q.id)).toEqual(['q1'])
    })
    await vi.waitFor(() => expect(storageHolds(SECRET)).toEqual([]))
    for (const key of ['routes', 'canvases', 'parchment-sync-queue']) {
      expect(localStorage.getItem(key), key).toMatch(/^sealed:v1:/)
    }
  })

  test('a reload reads back what was sealed', async () => {
    useRoutesStore().setRoutes([{ id: 'r2', name: SECRET } as Route])
    await vi.waitFor(() => expect(localStorage.getItem('routes')).toMatch(/^sealed:v1:/))

    setActivePinia(createPinia())
    const reloaded = useRoutesStore()
    await vi.waitFor(() => expect(reloaded.routes.map(r => r.id)).toEqual(['r2']))
  })

  test('a fetch that lands before the vault opens keeps offline rows from storage', async () => {
    localStorage.setItem('routes', JSON.stringify([{ id: 'offline-1', name: 'Drawn offline' }]))
    const routes = useRoutesStore()
    routes.setRoutes([{ id: 'r1', name: 'From server' } as Route])

    await vi.waitFor(() => expect(routes.routes.map(r => r.id)).toEqual(['offline-1', 'r1']))
  })

  test('sign-out leaves nothing sealed or readable behind', async () => {
    seedPlaintext()
    const routes = useRoutesStore()
    await vi.waitFor(() => expect(routes.routes).toHaveLength(1))

    await clearAllUserCaches()

    expect(localStorage.getItem('routes')).toBeNull()
    expect(localStorage.getItem('canvases')).toBeNull()
    expect(localStorage.getItem('parchment-sync-queue')).toBeNull()
  })
})
