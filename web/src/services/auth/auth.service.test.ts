import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { OfflineRequestError } from '@/lib/network-errors'

const state = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
const authStore = vi.hoisted(() => ({
  me: undefined as any,
  isImpersonating: false,
  updateUser: vi.fn(),
  unsetAuthenticatedUser: vi.fn(),
  setAuthenticatedUserPromise: vi.fn(),
  setAuthenticatedUser: vi.fn(),
  sessionId: null as string | null,
  startImpersonation: vi.fn(),
  stopImpersonation: vi.fn(),
  setPermissions: vi.fn(),
}))
const userService = vi.hoisted(() => ({ impersonateUser: vi.fn() }))

vi.mock('@/lib/platform/tauri', () => ({ isTauri: false, getIsTauri: async () => false }))
vi.mock('@/lib/api', () => ({ api: { get: state.get, post: state.post, defaults: { baseURL: 'https://home.test', headers: { common: {} } } }, isTauri: false }))
vi.mock('@/router', () => ({ default: {} }))
vi.mock('@/stores/auth.store', () => ({ useAuthStore: () => authStore }))
vi.mock('@/stores/identity/identity.store', () => ({ useIdentityStore: () => ({}) }))
vi.mock('@/stores/vehicles.store', () => ({ useVehiclesStore: () => ({}) }))
vi.mock('@/stores/preferences/account-preferences', () => ({ adoptAccountPreferences: vi.fn() }))
vi.mock('@/services/app.service', () => ({ useAppService: () => ({}) }))
vi.mock('@/services/integrations/integrations.service', () => ({ useIntegrationService: () => ({}) }))
vi.mock('@/services/auth/user-cache.service', () => ({ clearAllUserCaches: vi.fn() }))
vi.mock('@/services/preferences.service', () => ({ fetchPreferences: vi.fn() }))
vi.mock('@/lib/platform/device-store', () => ({ auth: {} }))
vi.mock('@/services/auth/user.service', () => ({ useUserService: () => userService }))

import { api } from '@/lib/api'
import { useAuthService } from './auth.service'

const user = { id: '1', email: 'someone@example.com' }

describe('getAuthenticatedUser', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authStore.me = undefined
  })

  it('keeps a cached user signed in when launched offline', async () => {
    authStore.me = user
    state.get.mockRejectedValue(new OfflineRequestError({ method: 'get', url: 'auth/sessions/current' } as any))

    const result = await useAuthService().getAuthenticatedUser()
    await flushPromises()

    expect(result.user).toBe(user)
    expect(authStore.updateUser).not.toHaveBeenCalled()
    expect(authStore.unsetAuthenticatedUser).not.toHaveBeenCalled()
  })

  it('treats a first launch with no connection as signed out', async () => {
    state.get.mockRejectedValue(new OfflineRequestError({ method: 'get', url: 'auth/sessions/current' } as any))

    const result = await useAuthService().getAuthenticatedUser()

    expect(result.user).toBeNull()
    expect(authStore.updateUser).toHaveBeenCalledWith(null)
  })
})

describe('impersonation', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    state.get.mockResolvedValue({ data: { permissions: [] } })
    delete api.defaults.headers.common['Authorization']
  })

  it('sends requests as the impersonated user', async () => {
    const other = { id: '2' }
    userService.impersonateUser.mockResolvedValue({ sessionId: 'other-token', user: other })

    await useAuthService().impersonateUser('2')

    expect(authStore.startImpersonation).toHaveBeenCalledWith('other-token', other)
    expect(api.defaults.headers.common['Authorization']).toBe('Bearer other-token')
    expect(state.get).toHaveBeenCalledWith('auth/sessions/current/permissions')
  })

  it('goes back to the admin session when it ends', async () => {
    api.defaults.headers.common['Authorization'] = 'Bearer other-token'
    authStore.isImpersonating = true
    authStore.stopImpersonation.mockImplementation(() => {
      authStore.sessionId = 'admin-token'
    })

    await useAuthService().endImpersonation()

    expect(api.defaults.headers.common['Authorization']).toBe('Bearer admin-token')
    authStore.isImpersonating = false
  })

  it('leaves the header alone when nobody is being impersonated', async () => {
    api.defaults.headers.common['Authorization'] = 'Bearer admin-token'

    await useAuthService().endImpersonation()

    expect(authStore.stopImpersonation).not.toHaveBeenCalled()
    expect(api.defaults.headers.common['Authorization']).toBe('Bearer admin-token')
  })
})

describe('signIn', () => {
  it('sends only the sign-in request to the chosen server', async () => {
    state.post.mockRejectedValue(new Error('bad code'))

    await expect(useAuthService().signIn('someone@example.com', '12345678', 'https://other.test')).rejects.toThrow()

    expect(state.post).toHaveBeenCalledWith(
      'auth/sessions',
      { method: 'otp', email: 'someone@example.com', token: '12345678' },
      { baseURL: 'https://other.test' },
    )
    expect(api.defaults.baseURL).toBe('https://home.test')
  })
})
