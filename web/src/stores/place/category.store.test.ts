import { beforeEach, describe, expect, test, vi } from 'vitest'
import { ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import type { CategoryResult } from '@/types/search.types'
import { useCategoryStore } from '@/stores/place/category.store'
import { useCategoryPaletteStore } from '@/stores/place/category-palette.store'
import { api } from '@/lib/api'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))
vi.mock('vue-i18n', () => ({
  useI18n: () => ({ locale: ref('en'), t: (key: string) => key }),
}))

const cafe = {
  id: 'amenity/cafe',
  type: 'category',
  name: 'Cafe',
  tags: { amenity: 'cafe' },
  geometry: ['point'],
  searchable: true,
} as CategoryResult

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
  vi.clearAllMocks()
})

describe('category store', () => {
  test('loads categories once, then serves them from memory', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: { categories: [cafe], totalCount: 1 } })
    const store = useCategoryStore()
    expect(await store.loadCategories()).toEqual([cafe])
    expect(api.get).toHaveBeenCalledWith('/search/categories', {
      params: { maxResults: 1000 },
    })
    expect(await store.loadCategories()).toEqual([cafe])
    expect(api.get).toHaveBeenCalledTimes(1)
    expect(store.searchCategories('cafe')).toEqual([cafe])
  })

  test('returns nothing and records the message when the request fails', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    vi.mocked(api.get).mockRejectedValue(new Error('down'))
    const store = useCategoryStore()
    expect(await store.loadCategories()).toEqual([])
    expect(store.error).toBe('down')
    expect(store.loading).toBe(false)
  })
})

describe('category palette store', () => {
  test('starts on the fallback and adopts the server palette', async () => {
    const store = useCategoryPaletteStore()
    expect(store.getCategoryColor('food_and_drink', false)).toBe('#FF9933')
    vi.mocked(api.get).mockResolvedValue({
      data: {
        palette: [
          { id: 'default', label: 'Other', colors: { light: '#111111', dark: '#eeeeee' } },
        ],
      },
    })
    await store.loadPalette()
    expect(api.get).toHaveBeenCalledWith('/search/categories/palette')
    expect(store.getCategoryColor('food_and_drink', true)).toBe('#eeeeee')
    expect(store.categoryColors(false)).toEqual({ default: '#111111' })
  })

  test('keeps the current palette when the request fails', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('down'))
    const store = useCategoryPaletteStore()
    await store.loadPalette(true)
    expect(store.getCategoryColor('food_and_drink', false)).toBe('#FF9933')
  })
})
