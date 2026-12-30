import { describe, test, expect, vi } from 'vitest'

const get = vi.fn()
vi.mock('@/lib/api', () => ({ api: { get: (...args: unknown[]) => get(...args) } }))

const { fetchAlongRouteCategories } = await import('./route-search.service')

const categories = { driving: [{ id: 'group/food' }], cycling: [], walking: [] }

describe('fetchAlongRouteCategories', () => {
  test('fetches once per language', async () => {
    get.mockResolvedValue({ data: categories })
    await fetchAlongRouteCategories('en-US')
    expect(await fetchAlongRouteCategories('en-US')).toEqual(categories)
    await fetchAlongRouteCategories('es-ES')
    expect(get).toHaveBeenCalledTimes(2)
    expect(get).toHaveBeenCalledWith('/search/along-route/categories')
  })

  test('asks again after a failure', async () => {
    get.mockReset()
    get.mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({ data: categories })
    await expect(fetchAlongRouteCategories('fr-FR')).rejects.toThrow('offline')
    expect(await fetchAlongRouteCategories('fr-FR')).toEqual(categories)
  })
})
