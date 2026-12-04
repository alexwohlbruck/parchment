import { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { beforeEach, describe, expect, test, vi } from 'vitest'

const router = vi.hoisted(() => ({
  resolve: vi.fn(() => ({ meta: {} as { auth?: boolean } })),
  push: vi.fn(),
}))
const toast = vi.hoisted(() => ({ error: vi.fn() }))

vi.mock('@/lib/toast', () => ({ toast }))
vi.mock('@/stores/auth.store', () => ({ useAuthStore: vi.fn() }))

import type { Router } from 'vue-router'
import { redirectUnauthorized } from '@/router/guards'
import { api, setUnauthorizedHandler } from './api'

setUnauthorizedHandler(() => redirectUnauthorized(router as unknown as Router))

function failWith(status: number) {
  api.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
    throw new AxiosError('failed', 'ERR_BAD_REQUEST', config, {}, {
      status,
      statusText: 'Nope',
      data: {},
      headers: {},
      config,
    })
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  router.resolve.mockReturnValue({ meta: {} })
})

describe('api 401 handling', () => {
  test('sends a signed-out user on a protected page to sign in', async () => {
    failWith(401)
    await expect(api.get('/users/me')).rejects.toBeTruthy()
    expect(router.push).toHaveBeenCalledWith({ name: 'signin' })
    expect(toast.error).toHaveBeenCalled()
  })

  test('leaves a public page where it is', async () => {
    router.resolve.mockReturnValue({ meta: { auth: false } })
    failWith(401)
    await expect(api.get('/users/me')).rejects.toBeTruthy()
    expect(router.push).not.toHaveBeenCalled()
  })

  test('does not redirect on other statuses, and stays quiet when asked', async () => {
    failWith(500)
    await expect(api.get('/x', { silent: true })).rejects.toBeTruthy()
    expect(router.push).not.toHaveBeenCalled()
    expect(toast.error).not.toHaveBeenCalled()
  })
})
