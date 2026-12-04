import { beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { User } from '@/types/auth.types'
import { useAuthStore } from './auth.store'

vi.mock('@/lib/platform/tauri', () => ({ isTauri: false, getIsTauri: async () => false }))
vi.mock('@/lib/api', () => ({ isTauri: false }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: vi.fn() }) }))
vi.mock('@/lib/platform/device-store', () => ({ auth: {} }))

const admin = { id: 'admin' } as User
const other = { id: 'other' } as User

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
})

describe('impersonation', () => {
  test('swaps in the other user and restores the admin afterwards', async () => {
    const store = useAuthStore()
    await store.setAuthenticatedUser(admin, 'admin-token')
    store.startImpersonation('other-token', other)
    expect(store.isImpersonating).toBe(true)
    expect(store.me).toEqual(other)
    expect(store.sessionId).toBe('other-token')

    store.stopImpersonation()
    expect(store.isImpersonating).toBe(false)
    expect(store.me).toEqual(admin)
    expect(store.sessionId).toBe('admin-token')
  })

  test('stopping when not impersonating changes nothing', async () => {
    const store = useAuthStore()
    await store.setAuthenticatedUser(admin, 'admin-token')
    store.stopImpersonation()
    expect(store.me).toEqual(admin)
    expect(store.sessionId).toBe('admin-token')
  })
})
